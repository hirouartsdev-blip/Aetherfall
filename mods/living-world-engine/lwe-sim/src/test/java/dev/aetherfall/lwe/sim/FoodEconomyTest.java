package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.economy.AnimalDef;
import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.economy.CropDef;
import dev.aetherfall.lwe.sim.economy.FoodBook;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.sim.economy.Survey;
import dev.aetherfall.lwe.sim.economy.Herd;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.Schedule;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.SimConfig;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Lavoura, cercados e cozinha mantendo um acampamento vivo por meses, sem comida vinda de fora. */
class FoodEconomyTest {
    static final Key WHEAT = mc("wheat"), SEEDS = mc("wheat_seeds"), BREAD = mc("bread"), CARROT = mc("carrot");
    static final Key BEEF = mc("beef"), COOKED_BEEF = mc("cooked_beef"), EGG = mc("egg"), CHICKEN = mc("chicken");
    static final Key COW = mc("cow"), HEN = mc("chicken");
    static final Key FARMER = Key.lwe("farmer"), HERDER = Key.lwe("herder"), COOK = Key.lwe("cook");
    static final Key GATHERER = Key.lwe("gatherer"), HAULER = Key.lwe("hauler");
    static final Key GATHER_JOB = GATHERER;

    static Key mc(String path) { return new Key("minecraft", path); }

    public static final ItemCatalog CATALOG = ItemCatalog.of(Map.of(BREAD, 5, CARROT, 3, BEEF, 3, COOKED_BEEF, 8, CHICKEN, 2, mc("sweet_berries"), 2));

    static final FoodBook BOOK = new FoodBook(
            List.of(new CropDef(WHEAT, SEEDS, WHEAT, 1f, 1.6f, 48, List.of()),
                    new CropDef(CARROT, CARROT, CARROT, 2.8f, 0f, 48, List.of())),
            List.of(new AnimalDef(COW, List.of(WHEAT), 24, 48, List.of(new AnimalDef.Drop(BEEF, 1, 3)), Optional.empty(), 24, 4),
                    new AnimalDef(HEN, List.of(SEEDS), 12, 24, List.of(new AnimalDef.Drop(CHICKEN, 1, 1)),
                            Optional.of(new AnimalDef.Drop(EGG, 0, 1)), 24, 4)),
            List.of(new CookRecipe(Key.lwe("bread"), List.of(new CookRecipe.Ingredient(List.of(WHEAT), 3)), BREAD, 1, mc("crafting_table")),
                    new CookRecipe(Key.lwe("beef"), List.of(new CookRecipe.Ingredient(List.of(BEEF), 1)), COOKED_BEEF, 1, mc("campfire"))));

    static final Key LOG = mc("oak_log"), COBBLE = mc("cobblestone"), BERRIES = mc("sweet_berries");
    static final List<GatherDef> GATHER = List.of(
            new GatherDef(Key.lwe("wood"), LOG, 6, 64, false, false, List.of("#minecraft:logs"), 64),
            new GatherDef(Key.lwe("stone"), COBBLE, 10, 1, true, false, List.of(), 64),
            new GatherDef(Key.lwe("berries"), BERRIES, 4, 16, false, true, List.of("minecraft:sweet_berry_bush"), 0));

    /** Planície com floresta, vacas e galinhas por perto. */
    static final Survey MEADOW = new Survey(0, Map.of(Key.lwe("wood"), 300, Key.lwe("berries"), 20),
            Map.of(COW, 12, HEN, 9), 25);

    static Definitions definitions() {
        List<Key> jobs = List.of(GATHERER, HAULER, FARMER, HERDER, COOK);
        return Definitions.builder()
                .species(new SpeciesDef(GOBLIN, true, 300, Map.of(), jobs, Optional.empty(), 9))
                .faction(new FactionDef(MOSSFANG_CLAN, "Clã Presa-de-Musgo", Optional.empty(), List.of(GOBLIN), List.of(), FactionValues.DEFAULT))
                .profession(new ProfessionDef(GATHERER, WorkKind.GATHER, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(HAULER, WorkKind.HAUL, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(FARMER, WorkKind.FARM, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(HERDER, WorkKind.HERD, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(COOK, WorkKind.COOK, Schedule.DEFAULT, false))
                .build();
    }

    static WorldSim world(long seed) {
        WorldSim w = new WorldSim(definitions(), SimConfig.DEFAULT, WorldData.fresh(seed), new BudgetScheduler());
        w.setCatalog(CATALOG);
        w.setFoodBook(BOOK);
        w.setGatherables(GATHER);
        return w;
    }

    public static void run(WorldSim w, long from, long to) {
        for (long t = from; t <= to; t++) w.scheduler().tick(t, 1_000_000_000L);
    }

    /** Acampamento recém-fundado: só a comida da viagem e um punhado de sementes. */
    static Settlement camp(WorldSim w, int people, Key job) {
        Settlement s = settlement(w, "Toca", MOSSFANG_CLAN, 0, 0);
        s.setSurvey(MEADOW);
        for (int i = 0; i < people; i++) {
            Persona p = resident(w, s, "g" + i, GOBLIN);
            assertTrue(w.assignProfession(p, job));
        }
        w.stockIn(s, BREAD, people * 8, StockReason.GATHERED, 0);
        w.stockIn(s, SEEDS, 24, StockReason.GATHERED, 0);
        w.stockIn(s, CARROT, 12, StockReason.GATHERED, 0);
        return s;
    }

    static long alive(WorldSim w, Settlement s) {
        return s.residentList().stream().filter(id -> w.personas().get(id).filter(Persona::alive).isPresent()).count();
    }

    static long count(WorldSim w, Settlement s, Key profession) {
        return s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.alive() && p.profession().equals(Optional.of(profession))).count();
    }

    @Test
    void aCampFeedsItselfForTwoMonths() {
        WorldSim w = world(11);
        // Todos começam coletando: a própria aldeia precisa perceber a falta e mudar de ofício.
        Settlement s = camp(w, 20, GATHERER);
        List<String> diary = new ArrayList<>();
        long mostFarmers = 0;
        for (int day = 0; day < 60; day++) {
            run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
            mostFarmers = Math.max(mostFarmers, count(w, s, FARMER));
            if (day % 10 == 9) diary.add("dia " + (day + 1) + ": vivos=" + alive(w, s) + " reserva=" + String.format("%.1f", w.reserveDays(s))
                    + " canteiros=" + s.farm().totalPlots() + " vacas=" + s.farm().herd(COW).map(Herd::total).orElse(0)
                    + " galinhas=" + s.farm().herd(HEN).map(Herd::total).orElse(0) + " agricultores=" + count(w, s, FARMER) + " coletores=" + count(w, s, GATHERER));
        }
        String log = String.join("\n", diary);
        System.out.println(log);
        assertEquals(20, alive(w, s), "ninguém morre de fome\n" + log);
        float reserve = w.reserveDays(s);
        assertTrue(reserve >= 10 && reserve <= 70, "a reserva fica guardada, sem crescer sem fim: " + reserve + "\n" + log);
        assertTrue(s.farm().totalPlots() >= 40, "abriram lavoura para a população\n" + log);
        assertTrue(s.ledger().total(StockReason.COOKED) != 0, "cozinharam\n" + log);
        assertTrue(s.ledger().total(StockReason.FED) < 0, "alimentaram os animais\n" + log);
        assertTrue(mostFarmers >= 6, "coletores viraram agricultores\n" + log);
        assertTrue(count(w, s, GATHERER) >= 10, "com a despensa cheia, voltaram a coletar\n" + log);
        assertEquals(List.of(), s.ledger().reconcile(s.stockpile()), "todo item que entrou ou saiu foi registrado");
    }

    @Test
    void herdsKeepTheirBreedingStockEvenWhenHungry() {
        WorldSim w = world(12);
        Settlement s = camp(w, 12, HERDER);
        // quase sem comida: a pressão é para abater tudo, mas o plantel tem que sobrar
        w.stockOut(s, BREAD, 1000, StockReason.ADMIN, 0);
        w.stockIn(s, WHEAT, 600, StockReason.ADMIN, 0);
        w.stockIn(s, SEEDS, 600, StockReason.ADMIN, 0);
        int minCows = Integer.MAX_VALUE;
        for (int day = 0; day < 30; day++) {
            run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
            int cows = s.farm().herd(COW).map(Herd::adults).orElse(0);
            if (day >= 10) minCows = Math.min(minCows, cows);
        }
        Herd cows = s.farm().herd(COW).orElseThrow();
        assertTrue(minCows >= 2, "nunca abateram o último casal: mínimo " + minCows);
        assertTrue(s.ledger().flow(BEEF, StockReason.PRODUCED) > 0, "mas abateram o que sobrava");
        assertTrue(cows.capacity() >= 10, "construíram o cercado");
        assertTrue(s.ledger().flow(EGG, StockReason.PRODUCED) > 0, "as galinhas botaram ovos");
    }

    @Test
    void gatherersBringWhatTheRegionHas() {
        WorldSim w = world(14);
        Settlement forest = camp(w, 6, GATHERER);
        run(w, 0, 3 * SimTime.TICKS_PER_DAY);
        int logs = forest.stockpile().count(LOG), cobble = forest.stockpile().count(COBBLE);
        assertTrue(logs >= 64 && logs < 64 + 6, "juntaram troncos até a meta e pararam: " + logs);
        assertTrue(cobble >= 64 && cobble < 64 + 10, "e pedra do subsolo: " + cobble);

        WorldSim w2 = world(15);
        Settlement desert = camp(w2, 6, GATHER_JOB);
        desert.setSurvey(new Survey(0, Map.of(), Map.of(), 25)); // deserto: sem árvores, sem animais
        run(w2, 0, 3 * SimTime.TICKS_PER_DAY);
        assertEquals(0, desert.stockpile().count(LOG), "sem árvores na região, nada de madeira");
        assertTrue(desert.stockpile().count(COBBLE) > 0, "pedra existe em qualquer lugar");
        assertEquals(0, desert.farm().herd(COW).map(Herd::total).orElse(0), "sem vacas na região, ninguém captura vaca");
        assertEquals(List.of(), desert.ledger().reconcile(desert.stockpile()));
    }

    @Test
    void woodNeverOutpacesTheForest() {
        // Floresta pequena (200 troncos achados) que repõe 5% por dia: no máximo 10 troncos por dia,
        // por mais coletores que a aldeia tenha e por mais madeira que peça.
        GatherDef wood = new GatherDef(Key.lwe("wood"), LOG, 6, 64, false, false, List.of("#minecraft:logs"), 500, 0.05f);
        WorldSim w = world(16);
        w.setGatherables(List.of(wood, GATHER.get(1), GATHER.get(2)));
        Settlement s = camp(w, 20, GATHERER);
        s.setSurvey(new Survey(0, Map.of(Key.lwe("wood"), 200), Map.of(), 25));
        assertEquals(10, wood.dailyQuota(s.survey()));
        int before = 0;
        for (int day = 0; day < 5; day++) {
            run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
            int logs = s.stockpile().count(LOG);
            assertTrue(logs - before <= 10, "dia " + (day + 1) + ": tiraram " + (logs - before) + " troncos, a floresta só repõe 10");
            assertTrue(logs - before >= 9, "dia " + (day + 1) + ": mas tiraram o que podiam (" + (logs - before) + ")");
            before = logs;
        }
        // A conta do dia sobrevive ao salvar: reiniciar o servidor não libera uma cota nova.
        var json = Settlement.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        Settlement back = Settlement.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        long today = 5 * SimTime.TICKS_PER_DAY / SimTime.TICKS_PER_DAY - 1;
        assertEquals(s.farm().takenOn(today, Key.lwe("wood")), back.farm().takenOn(today, Key.lwe("wood")));
        assertTrue(back.farm().takenOn(today, Key.lwe("wood")) > 0);
        assertEquals(List.of(), s.ledger().reconcile(s.stockpile()));
    }

    @Test
    void farTreesCountButYieldLess() {
        // Assentamento sem árvores dentro, mas com floresta até o alcance: buscam longe, rendendo metade.
        GatherDef wood = new GatherDef(Key.lwe("wood"), LOG, 6, 64, false, false, List.of(), 64, 0.05f, 128);
        Survey onlyFar = new Survey(0, Map.of(), Map.of(), 25, Map.of(Key.lwe("wood"), 64));
        assertEquals(0.5f, wood.availability(onlyFar), 1e-6, "64 achados longe valem 32 perto");
        assertEquals(3, wood.dailyQuota(onlyFar), "a cota conta as árvores de longe também");
        WorldSim w = world(17);
        w.setGatherables(List.of(wood, GATHER.get(1), GATHER.get(2)));
        Settlement s = camp(w, 6, GATHERER);
        s.setSurvey(new Survey(0, Map.of(), Map.of(), 25, Map.of(Key.lwe("wood"), 2000)));
        run(w, 0, SimTime.TICKS_PER_DAY);
        assertTrue(s.stockpile().count(LOG) > 0, "trouxeram madeira de fora do assentamento");
        var json = Survey.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s.survey()).getOrThrow();
        assertEquals(s.survey(), Survey.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void farmSurvivesSaveAndLoad() {
        WorldSim w = world(13);
        Settlement s = camp(w, 10, FARMER);
        run(w, 0, 3 * SimTime.TICKS_PER_DAY);
        var json = Settlement.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        Settlement back = Settlement.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(s.farm().totalPlots(), back.farm().totalPlots());
        assertEquals(s.farm().fields().size(), back.farm().fields().size());
        assertEquals(s.farm().herds().size(), back.farm().herds().size());
        assertEquals(s.survey(), back.survey());
        assertEquals(List.of(), back.ledger().reconcile(back.stockpile()));
    }
}
