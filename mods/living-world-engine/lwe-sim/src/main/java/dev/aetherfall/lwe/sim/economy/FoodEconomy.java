package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.life.WorkKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Uma hora de trabalho agrícola de um assentamento: plantar, colher, abrir canteiros, cuidar dos
 * cercados (capturar, procriar, abater sem acabar com o rebanho) e cozinhar.
 *
 * <p>Quanto se faz depende de quantos moradores estão trabalhando em cada ofício nesta hora: as
 * horas de trabalho viram "créditos" que as tarefas gastam, e o que sobra passa para a hora seguinte.
 * Tudo que entra ou sai do estoque passa pelo livro-caixa.
 */
public final class FoodEconomy {
    /** Acesso ao estoque do assentamento (com lançamento no livro). */
    public interface Stock {
        int count(Key item);
        int in(Key item, int amount, StockReason reason);
        int out(Key item, int amount, StockReason reason);
        Iterable<Key> items();
    }

    /** O que aconteceu nesta hora (para testes e diagnóstico). */
    public record Report(int harvested, int sown, int plotsOpened, int born, int captured, int slaughtered,
                         int cooked, int products) {}

    private final FoodBook book;
    private final ItemCatalog catalog;
    private final EconomyConfig config;
    private final Map<WorkKind, Float> credits = new EnumMap<>(WorkKind.class);

    public FoodEconomy(FoodBook book, ItemCatalog catalog, EconomyConfig config) {
        this.book = book;
        this.catalog = catalog;
        this.config = config;
    }

    /** Dias de comida guardada para {@code residents} moradores que comem {@code dailyPoints} cada. */
    public static float reserveDays(Stock stock, ItemCatalog catalog, int residents, float dailyPoints) {
        if (residents <= 0 || dailyPoints <= 0) return Float.POSITIVE_INFINITY;
        long points = 0;
        for (Key k : stock.items()) points += (long) catalog.nutrition(k) * stock.count(k);
        return points / (residents * dailyPoints);
    }

    public Report hour(Farm farm, Stock stock, Map<WorkKind, Integer> labor, int residents, float dailyPoints,
                       long now, SplittableRandom random) {
        for (var e : labor.entrySet()) credits.merge(e.getKey(), (float) e.getValue(), Float::sum);
        float reserve = reserveDays(stock, catalog, residents, dailyPoints);
        boolean hungry = reserve < config.reserveDays();
        // Despensa com o dobro da reserva: colhem o que já está plantado, mas não semeiam de novo.
        boolean stocked = reserve >= 2f * config.reserveDays();
        int[] r = new int[8];
        farming(farm, stock, residents, stocked, now, random, r);
        husbandry(farm, stock, hungry, now, random, r);
        cooking(farm, stock, r);
        // Crédito não acumula sem limite: no máximo um dia de trabalho guardado por ofício.
        credits.replaceAll((k, v) -> Math.min(v, 24f * Math.max(1, labor.getOrDefault(k, 0))));
        return new Report(r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7]);
    }

    private boolean spend(WorkKind kind, float amount) {
        float have = credits.getOrDefault(kind, 0f);
        if (have < amount) return false;
        credits.put(kind, have - amount);
        return true;
    }

    // ------------------------------------------------------------------ lavoura

    private void farming(Farm farm, Stock stock, int residents, boolean stocked, long now, SplittableRandom random, int[] r) {
        float perPlot = 1f / config.plotsPerFarmerHour();
        // 1. colher o que amadureceu
        for (Field f : farm.fields()) {
            CropDef crop = book.crop(f.crop()).orElse(null);
            if (crop == null || !f.planted() || now - f.plantedAt() < crop.growHours() * 1000L) continue;
            if (!spend(WorkKind.FARM, f.sown() * perPlot)) break;
            int product = round(f.sown() * crop.productPerPlot(), random);
            int seeds = round(f.sown() * crop.seedsPerPlot(), random);
            r[0] += stock.in(crop.product(), product, StockReason.PRODUCED);
            if (seeds > 0) stock.in(crop.seed(), seeds, StockReason.PRODUCED);
            f.clear();
        }
        if (stocked) return;
        // 2. semear os canteiros vazios (escolhe de novo a cultura se acabou a semente)
        for (Field f : farm.fields()) {
            if (f.planted() || f.plots() == 0) continue;
            CropDef crop = book.crop(f.crop()).orElse(null);
            if (crop == null || stock.count(crop.seed()) == 0) {
                crop = bestCropWithSeeds(stock);
                if (crop == null) break;
                f.setCrop(crop.id());
            }
            int n = Math.min(f.plots(), stock.count(crop.seed()));
            int affordable = (int) (credits.getOrDefault(WorkKind.FARM, 0f) / perPlot);
            n = Math.min(n, affordable);
            if (n <= 0) break;
            spend(WorkKind.FARM, n * perPlot);
            n = stock.out(crop.seed(), n, StockReason.PLANTED);
            f.sow(now, n);
            r[1] += n;
        }
        // 3. abrir mais canteiros até o tamanho que a população pede
        int want = residents * config.plotsPerResident() - farm.totalPlots();
        while (want > 0 && spend(WorkKind.FARM, 1f / config.plotsClearedPerHour())) {
            CropDef crop = bestCropWithSeeds(stock);
            if (crop == null) break;
            Field f = farm.fields().stream().filter(x -> x.crop().equals(crop.id()) && !x.planted()).findFirst()
                    .orElseGet(() -> farm.addField(Field.fallow(crop.id(), 0)));
            f.grow(1);
            want--;
            r[2]++;
        }
    }

    /** A cultura com semente no estoque que dá mais comida por canteiro. */
    private CropDef bestCropWithSeeds(Stock stock) {
        return book.crops().stream().filter(c -> stock.count(c.seed()) > 0)
                .max(Comparator.comparingDouble(c -> c.productPerPlot() * Math.max(1, catalog.nutrition(c.product()))))
                .orElse(null);
    }

    // ------------------------------------------------------------------ cercados

    private void husbandry(Farm farm, Stock stock, boolean hungry, long now, SplittableRandom random, int[] r) {
        for (AnimalDef a : book.animals()) {
            Herd h = farm.herdOrCreate(a.id());
            h.growUp(now, a.growUpHours() * 1000);
            // produtos sem abate (ovos, lã)
            if (a.product().isPresent() && h.adults() > 0 && now - h.lastProduct >= a.productHours() * 1000L) {
                AnimalDef.Drop d = a.product().get();
                int n = 0;
                for (int i = 0; i < h.adults(); i++) n += random.nextInt(d.min(), d.max() + 1);
                r[7] += stock.in(d.item(), n, StockReason.PRODUCED);
                h.lastProduct = now;
            }
            // construir cercado
            if (h.capacity() < config.penTarget() && spend(WorkKind.HERD, 1f / config.penSpacesPerHerdHour())) h.enlarge(1);
            // capturar animal selvagem enquanto não há casal para procriar
            if (h.adults() < 2 && !h.full() && spend(WorkKind.HERD, 1f)) {
                if (random.nextFloat() < config.captureChance()) {
                    h.addAdult();
                    r[4]++;
                }
            }
            // procriar: um casal come 2 rações e tem 1 filhote
            if (h.adults() >= 2 && !h.full() && now - h.lastBreed >= a.breedCooldownHours() * 1000L) {
                int pairs = Math.min(h.adults() / 2, h.capacity() - h.total());
                for (int i = 0; i < pairs && spend(WorkKind.HERD, 0.25f); i++) {
                    Key feed = feedFor(a, stock);
                    if (feed == null) break;
                    stock.out(feed, 2, StockReason.FED);
                    h.born(now);
                    r[3]++;
                }
                h.lastBreed = now;
            }
            // abater: sempre sobra o plantel; abate mais quando falta comida ou o cercado lotou
            int spare = h.adults() - a.breedingStock();
            int toCull = hungry ? spare : (h.full() ? Math.min(spare, 1 + h.total() - h.capacity()) : 0);
            for (int i = 0; i < toCull && spend(WorkKind.HERD, 0.5f); i++) {
                h.removeAdult();
                for (AnimalDef.Drop d : a.meat()) stock.in(d.item(), random.nextInt(d.min(), d.max() + 1), StockReason.PRODUCED);
                r[5]++;
            }
        }
    }

    private Key feedFor(AnimalDef a, Stock stock) {
        for (Key f : a.feed()) if (stock.count(f) >= 2) return f;
        return null;
    }

    // ------------------------------------------------------------------ cozinha

    private void cooking(Farm farm, Stock stock, int[] r) {
        float perBatch = 1f / config.cookBatchesPerHour();
        while (credits.getOrDefault(WorkKind.COOK, 0f) >= perBatch) {
            Plan best = null;
            for (CookRecipe rec : book.recipes()) {
                if (!farm.stations().contains(rec.station())) continue;
                Plan p = plan(rec, stock);
                if (p != null && (best == null || p.gain > best.gain)) best = p;
            }
            if (best == null) return;
            spend(WorkKind.COOK, perBatch);
            for (int i = 0; i < best.items.size(); i++) stock.out(best.items.get(i), best.counts.get(i), StockReason.COOKED);
            stock.in(best.recipe.output(), best.recipe.count(), StockReason.COOKED);
            r[6]++;
        }
    }

    private record Plan(CookRecipe recipe, List<Key> items, List<Integer> counts, int gain) {}

    /** Ingredientes escolhidos (o que há mais no estoque) e quanto a receita aumenta a comida. */
    private Plan plan(CookRecipe rec, Stock stock) {
        List<Key> items = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        int inputPoints = 0;
        Map<Key, Integer> using = new java.util.HashMap<>();
        for (CookRecipe.Ingredient ing : rec.inputs()) {
            Key pick = null;
            for (Key option : ing.options()) {
                int free = stock.count(option) - using.getOrDefault(option, 0) - reserved(option);
                if (free >= ing.count() && (pick == null || stock.count(option) > stock.count(pick))) pick = option;
            }
            if (pick == null) return null;
            using.merge(pick, ing.count(), Integer::sum);
            items.add(pick);
            counts.add(ing.count());
            inputPoints += catalog.nutrition(pick) * ing.count();
        }
        int gain = catalog.nutrition(rec.output()) * rec.count() - inputPoints;
        return gain > 0 ? new Plan(rec, items, counts, gain) : null;
    }

    /** Sementes e ração não vão para a panela. */
    private int reserved(Key item) {
        int keep = 0;
        for (CropDef c : book.crops()) if (c.seed().equals(item) && !c.seed().equals(c.product())) keep = Integer.MAX_VALUE / 4;
        for (CropDef c : book.crops()) if (c.seed().equals(item) && c.seed().equals(c.product())) keep = Math.max(keep, config.feedReserve() * 2);
        for (AnimalDef a : book.animals()) if (a.feed().contains(item)) keep = Math.max(keep, config.feedReserve());
        return keep;
    }

    private static int round(float x, SplittableRandom random) {
        int base = (int) x;
        return base + (random.nextFloat() < x - base ? 1 : 0);
    }
}
