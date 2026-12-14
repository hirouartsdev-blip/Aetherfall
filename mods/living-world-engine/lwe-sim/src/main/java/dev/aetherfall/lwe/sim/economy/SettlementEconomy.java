package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.build.Blueprints;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingAccess;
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
 * Uma hora de trabalho de um assentamento: coletar o que a região oferece, plantar, colher, abrir
 * canteiros, cuidar dos cercados (capturar, procriar, abater sem acabar com o rebanho) e cozinhar.
 *
 * <p>Quanto se faz depende de quantos moradores estão trabalhando em cada ofício nesta hora: as
 * horas de trabalho viram "créditos" que as tarefas gastam, e o que sobra passa para a hora seguinte.
 * Tudo que entra ou sai do estoque passa pelo livro-caixa.
 */
public final class SettlementEconomy {
    /** Acesso ao estoque do assentamento (com lançamento no livro). */
    public interface Stock {
        int count(Key item);
        int in(Key item, int amount, StockReason reason);
        int out(Key item, int amount, StockReason reason);
        Iterable<Key> items();
        /** Pilhas livres no estoque. */
        int freeSlots();
    }

    /** O que aconteceu nesta hora (para testes e diagnóstico). */
    public record Report(int harvested, int sown, int plotsOpened, int born, int captured, int slaughtered,
                         int cooked, int products, int gathered, int crafted, int delivered, int placed) {}

    /** Pilhas do estoque que a coleta nunca ocupa (ficam para colheita, abate e cozinha). */
    static final int RESERVED_SLOTS = 4;

    private final FoodBook book;
    private final List<GatherDef> gatherables;
    private final Blueprints blueprints;
    private final java.util.function.Predicate<Key> raw;
    /** Itens brutos: coletados, plantados, criados ou comprados de comerciantes (nunca fabricados aqui). */
    private final java.util.Set<Key> rawItems = new java.util.HashSet<>();
    /** Fração de combustível já paga (uma unidade de carvão ou tronco queima 8 receitas de fornalha). */
    private float fuel;
    private final ItemCatalog catalog;
    private final EconomyConfig config;
    private final Map<WorkKind, Float> credits = new EnumMap<>(WorkKind.class);

    public SettlementEconomy(FoodBook book, List<GatherDef> gatherables, Blueprints blueprints, ItemCatalog catalog,
                             EconomyConfig config) {
        this.book = book;
        this.gatherables = List.copyOf(gatherables);
        this.blueprints = blueprints;
        gatherables.forEach(g -> rawItems.add(g.item()));
        book.crops().forEach(c -> { rawItems.add(c.seed()); rawItems.add(c.product()); });
        book.animals().forEach(a -> { a.meat().forEach(d -> rawItems.add(d.item())); a.product().ifPresent(d -> rawItems.add(d.item())); });
        this.raw = rawItems::contains;
        this.catalog = catalog;
        this.config = config;
    }

    /** Material que só chega por comércio (osso, corante): bruto como o coletado, nunca fabricado na vila. */
    public void addTraded(java.util.Collection<Key> items) {
        rawItems.addAll(items);
    }

    /** Dias de comida guardada para {@code residents} moradores que comem {@code dailyPoints} cada. */
    public static float reserveDays(Stock stock, ItemCatalog catalog, int residents, float dailyPoints) {
        if (residents <= 0 || dailyPoints <= 0) return Float.POSITIVE_INFINITY;
        long points = 0;
        for (Key k : stock.items()) points += (long) catalog.nutrition(k) * stock.count(k);
        return points / (residents * dailyPoints);
    }

    /**
     * @param survey  o que há na região (limita coleta e captura de animais)
     * @param demand  quanto de cada item a aldeia precisa além do normal (ex.: material de uma obra)
     */
    public Report hour(Farm farm, List<Building> buildings, Stock stock, Survey survey, Map<Key, Integer> demand,
                       Map<WorkKind, Integer> labor, int residents, float dailyPoints, long now, SplittableRandom random) {
        for (var e : labor.entrySet()) credits.merge(e.getKey(), (float) e.getValue(), Float::sum);
        float reserve = reserveDays(stock, catalog, residents, dailyPoints);
        boolean hungry = reserve < config.reserveDays();
        // Despensa com o dobro da reserva: colhem o que já está plantado, mas não semeiam de novo.
        boolean stocked = reserve >= 2f * config.reserveDays();
        int[] r = new int[12];
        building(buildings, stock, r, true);
        gathering(farm, stock, survey, demand, hungry, now, random, r);
        fishing(stock, survey, random, r);
        crafting(farm, stock, demand, r);
        farming(farm, stock, residents, stocked, demand, now, random, r);
        husbandry(farm, stock, survey, hungry, now, random, r);
        cooking(farm, stock, r);
        building(buildings, stock, r, false);
        // Crédito não acumula sem limite: no máximo um dia de trabalho guardado por ofício.
        credits.replaceAll((k, v) -> Math.min(v, 24f * Math.max(1, labor.getOrDefault(k, 0))));
        return new Report(r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7], r[8], r[9], r[10], r[11]);
    }

    private boolean spend(WorkKind kind, float amount) {
        float have = credits.getOrDefault(kind, 0f);
        if (have < amount) return false;
        credits.put(kind, have - amount);
        return true;
    }

    // ------------------------------------------------------------------ coleta

    /**
     * Cada hora de coletor vai para o recurso que mais falta, entre os que a região tem. Material
     * bruto tenta ficar na meta de estoque dele (mais o que uma obra pedir); comida silvestre
     * só é procurada com a reserva baixa. O rendimento cai quando a região tem pouco do recurso.
     *
     * <p>A coleta abstrata não muda o mundo (as árvores continuam lá); a coleta física, perto dos
     * jogadores, é outra etapa. Recurso com reposição limitada (madeira) tem cota diária: a aldeia
     * só tira por dia o que a região repõe, nunca mais que isso.
     */
    private void gathering(Farm farm, Stock stock, Survey survey, Map<Key, Integer> demand, boolean hungry,
                           long now, SplittableRandom random, int[] r) {
        long day = Math.floorDiv(now, dev.aetherfall.lwe.sim.time.SimTime.TICKS_PER_DAY);
        while (credits.getOrDefault(WorkKind.GATHER, 0f) >= 1f) {
            GatherDef best = null;
            float bestScore = 0f;
            for (GatherDef g : gatherables) {
                if (g.mined()) continue;   // pedra e minério só vêm da mineração em grupo
                float avail = g.availability(survey);
                if (avail <= 0f) continue;
                if (farm.takenOn(day, g.id()) >= g.dailyQuota(survey)) continue;
                int want = g.food() ? (hungry ? config.rawTarget() * 4 : 0)
                        : g.stockTarget() + demand.getOrDefault(g.item(), 0);
                int have = stock.count(g.item());
                if (want <= have) continue;
                float score = (want - have) / (float) Math.max(1, want) * avail;
                if (score > bestScore) { bestScore = score; best = g; }
            }
            if (best == null) return;
            // As últimas pilhas livres ficam para a colheita e os abates.
            if (stock.freeSlots() <= RESERVED_SLOTS) return;
            spend(WorkKind.GATHER, 1f);
            int n = round(best.perWorkerHour() * best.availability(survey), random);
            int quota = best.dailyQuota(survey);
            if (quota != Integer.MAX_VALUE) n = Math.min(n, quota - farm.takenOn(day, best.id()));
            int got = stock.in(best.item(), n, StockReason.PRODUCED);
            if (quota != Integer.MAX_VALUE) farm.take(day, best.id(), got);
            // Recurso renovável (árvore): o que saiu no papel tem que sair do mundo também, com replantio.
            if (best.regrowthPerDay() > 0f) farm.oweFelling(best.item(), got);
            r[8] += got;
            if (got < n) return; // estoque cheio
        }
    }

    // ------------------------------------------------------------------ pesca (item 3.6)

    /** Peixe que o pescador tira, de 10 em 10: 7 bacalhaus e 3 salmões (como a pesca do jogo, sem tesouros). */
    static final Key COD = new Key("minecraft", "cod"), SALMON = new Key("minecraft", "salmon");

    /**
     * Pescador longe dos jogadores: cada hora de trabalho rende peixe conforme a água que o levantamento achou (o
     * coletável de peixe, {@code fish.json}). Sem água por perto, não pesca. Perto de um jogador, quem pesca é o corpo
     * (Fisher), de verdade; aqui as horas dele também contam, como as do lavrador.
     */
    private void fishing(Stock stock, Survey survey, SplittableRandom random, int[] r) {
        GatherDef fish = null;
        for (GatherDef g : gatherables) if (g.item().equals(COD)) fish = g;
        if (fish == null) return;
        float avail = fish.availability(survey);
        while (credits.getOrDefault(WorkKind.FISH, 0f) >= 1f) {
            spend(WorkKind.FISH, 1f);
            if (avail <= 0f || stock.freeSlots() <= RESERVED_SLOTS) continue;
            int n = round(fish.perWorkerHour() * 1.5f * avail, random);
            for (int i = 0; i < n; i++) {
                Key k = random.nextInt(10) < 7 ? COD : SALMON;
                r[8] += stock.in(k, 1, StockReason.PRODUCED);
            }
        }
    }

    // ------------------------------------------------------------------ oficina

    /** Itens que se obtêm sem receita (coleta, lavoura, criação). */
    public boolean isRaw(Key item) { return raw.test(item); }

    /**
     * Artesãos (e construtores sem obra para tocar) fazem os materiais que a obra pede: tábuas,
     * escadas, portas, vidro... Cada receita precisa da sua estação; se falta uma estação que se pode
     * fabricar (fornalha), ela é feita e instalada como qualquer outro material.
     */
    private void crafting(Farm farm, Stock stock, Map<Key, Integer> demand, int[] r) {
        if (demand.isEmpty()) return;
        float per = 1f / config.craftBatchesPerHour();
        Map<Key, Integer> made = new java.util.HashMap<>();
        // Os mais fundos da árvore primeiro (tábua antes da porta): a ordem de entrada da expansão é do topo para baixo.
        List<Key> order = new ArrayList<>(demand.keySet());
        java.util.Collections.reverse(order);
        boolean progress = true;
        while (progress) {
            progress = false;
            for (Key item : order) {
                if (raw.test(item)) continue;
                if (made.getOrDefault(item, 0) >= demand.get(item)) continue;
                CookRecipe rec = blueprints.recipeFor(item).orElse(null);
                if (rec == null || !stationReady(rec.station(), farm, stock, r)) continue;
                List<Key> picks = new ArrayList<>();
                boolean ok = true;
                for (CookRecipe.Ingredient in : rec.inputs()) {
                    Key k = blueprints.pick(in, stock::count, raw);
                    if (stock.count(k) < in.count()) { ok = false; break; }
                    picks.add(k);
                }
                boolean furnace = rec.station().path().equals("furnace");
                if (!ok || (furnace && !fuelReady(stock))) continue;
                if (!spend(WorkKind.CRAFT, per) && !spend(WorkKind.BUILD, per)) return;
                for (int i = 0; i < picks.size(); i++) stock.out(picks.get(i), rec.inputs().get(i).count(), StockReason.CRAFTED);
                if (furnace) fuel -= 1f / 8f;
                stock.in(rec.output(), rec.count(), StockReason.CRAFTED);
                made.merge(item, rec.count(), Integer::sum);
                r[9]++;
                progress = true;
            }
        }
    }

    private boolean stationReady(Key station, Farm farm, Stock stock, int[] r) {
        if (station.namespace().equals("livingworld") && station.path().equals("hand")) return true;
        if (farm.stations().contains(station)) return true;
        // a estação existe como item (fornalha, cortador de pedra): instala
        if (stock.count(station) > 0 && stock.out(station, 1, StockReason.BUILT) == 1) {
            farm.addStation(station);
            return true;
        }
        return false;
    }

    /** Garante combustível para a próxima receita de fornalha: carvão, carvão vegetal ou tronco. */
    private boolean fuelReady(Stock stock) {
        if (fuel > 0f) return true;
        for (Key k : stock.items()) {
            boolean ok = k.path().equals("coal") || k.path().equals("charcoal") || k.path().endsWith("_log");
            if (ok && stock.out(k, 1, StockReason.FUEL) == 1) {
                fuel += 1f;
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ obra

    /**
     * Construtores levam material do estoque ao canteiro e erguem a obra até onde o material permite.
     * Primeiro só entregam (antes da coleta, para abrir espaço no estoque); no fim da hora entregam o que
     * foi feito e colocam blocos.
     */
    private void building(List<Building> buildings, Stock stock, int[] r, boolean deliverOnly) {
        Building b = buildings.stream().filter(x -> x.stage() != Building.Stage.DONE && !x.parked()).findFirst()
                .or(() -> buildings.stream().filter(x -> x.stage() != Building.Stage.DONE).findFirst()).orElse(null);
        if (b == null) return;
        float carryCost = 1f / config.carryPerBuilderHour();
        for (var e : b.remaining().entrySet()) {
            int have = stock.count(e.getKey());
            if (have <= 0) continue;
            int want = Math.min(have, e.getValue());
            float credit = Math.max(credits.getOrDefault(WorkKind.BUILD, 0f), 0f) + credits.getOrDefault(WorkKind.HAUL, 0f);
            want = Math.min(want, (int) (credit / carryCost));
            if (want <= 0) break;
            int moved = stock.out(e.getKey(), want, StockReason.BUILT);
            if (!spend(WorkKind.HAUL, moved * carryCost)) spend(WorkKind.BUILD, moved * carryCost);
            BuildingAccess.deliver(b, e.getKey(), moved);
            r[10] += moved;
        }
        if (deliverOnly) return;
        // Lote recusado no mundo (árvore, morro, bloco de jogador): a obra não anda no papel enquanto não muda de lugar.
        if (!b.blocked().isEmpty()) return;
        float c = credits.getOrDefault(WorkKind.BUILD, 0f);
        int moved = BuildingAccess.advance(b, (int) (c * config.stepsPerBuilderHour()));
        spend(WorkKind.BUILD, moved / config.stepsPerBuilderHour());
        r[11] += moved;
    }

    // ------------------------------------------------------------------ lavoura

    private void farming(Farm farm, Stock stock, int residents, boolean stocked, Map<Key, Integer> demand, long now,
                         SplittableRandom random, int[] r) {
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
        // Uma obra (ou a reserva) pede o produto de uma lavoura (ex.: trigo para o fardo de feno): planta isso
        // primeiro, mesmo com a comida em dia, até cobrir o que falta contando o que já está crescendo.
        CropDef wanted = null;
        int wantedPlots = 0;
        for (CropDef c : book.crops()) {
            int need = demand.getOrDefault(c.product(), 0);
            if (need <= 0 || stock.count(c.seed()) == 0) continue;
            float growing = 0;
            for (Field f : farm.fields()) if (f.planted() && f.crop().equals(c.id())) growing += f.sown() * c.productPerPlot();
            int shortPlots = (int) Math.ceil((need - stock.count(c.product()) - growing) / Math.max(0.01f, c.productPerPlot()));
            if (shortPlots > wantedPlots) {
                wanted = c;
                wantedPlots = shortPlots;
            }
        }
        if (stocked && wanted == null) return;
        // 2. semear os canteiros vazios (escolhe de novo a cultura se acabou a semente)
        for (Field f : farm.fields()) {
            if (f.planted() || f.plots() == 0) continue;
            CropDef crop = book.crop(f.crop()).orElse(null);
            if (wanted != null && wantedPlots > 0) {
                crop = wanted;
                f.setCrop(crop.id());
            } else if (stocked) {
                break;
            } else if (crop == null || stock.count(crop.seed()) == 0) {
                crop = bestCropWithSeeds(stock);
                if (crop == null) break;
                f.setCrop(crop.id());
            }
            int n = Math.min(f.plots(), stock.count(crop.seed()));
            if (crop == wanted && wantedPlots > 0) n = Math.min(n, wantedPlots);
            int affordable = (int) (credits.getOrDefault(WorkKind.FARM, 0f) / perPlot);
            n = Math.min(n, affordable);
            if (n <= 0) break;
            spend(WorkKind.FARM, n * perPlot);
            n = stock.out(crop.seed(), n, StockReason.PLANTED);
            f.sow(now, n);
            if (crop == wanted) wantedPlots -= n;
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

    private void husbandry(Farm farm, Stock stock, Survey survey, boolean hungry, long now, SplittableRandom random, int[] r) {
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
            // capturar animal selvagem enquanto não há casal para procriar (só se há desses animais na região)
            float wild = Math.min(1f, survey.animal(a.id()) / 8f);
            if (wild > 0f && h.adults() < 2 && !h.full() && spend(WorkKind.HERD, 1f)) {
                if (random.nextFloat() < config.captureChance() * wild) {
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
