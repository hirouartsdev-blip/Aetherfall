package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.build.Blueprints;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.economy.Survey;
import dev.aetherfall.lwe.sim.id.Key;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Uma aldeia escolhe, junta material, fabrica e ergue uma casa sozinha. */
class ConstructionTest {
    static final Key PLANKS = mc("oak_planks"), DOOR = mc("oak_door"), STICK = mc("stick"), TORCH = mc("torch"),
            COAL = mc("coal"), GLASS = mc("glass"), SAND = mc("sand"), FURNACE = mc("furnace");
    static final Key BUILDER = Key.lwe("builder"), ENGINEER = Key.lwe("engineer");
    static final Key TABLE = mc("crafting_table");

    static final List<CookRecipe> RECIPES = List.of(
            new CookRecipe(Key.lwe("planks"), List.of(new CookRecipe.Ingredient(List.of(LOG), 1)), PLANKS, 4, TABLE),
            new CookRecipe(Key.lwe("door"), List.of(new CookRecipe.Ingredient(List.of(PLANKS), 6)), DOOR, 3, TABLE),
            new CookRecipe(Key.lwe("stick"), List.of(new CookRecipe.Ingredient(List.of(PLANKS), 2)), STICK, 4, TABLE),
            new CookRecipe(Key.lwe("torch"), List.of(new CookRecipe.Ingredient(List.of(COAL), 1),
                    new CookRecipe.Ingredient(List.of(STICK), 1)), TORCH, 4, TABLE),
            new CookRecipe(Key.lwe("furnace"), List.of(new CookRecipe.Ingredient(List.of(COBBLE), 8)), FURNACE, 1, TABLE),
            new CookRecipe(Key.lwe("glass"), List.of(new CookRecipe.Ingredient(List.of(SAND), 1)), GLASS, 1, mc("furnace")));

    static BuildingPlan hut(int beds) {
        BuildingDef def = new BuildingDef(Key.lwe("hut"), BuildingFunction.HOUSING, mc("village/hut"), List.of(), 0);
        return new BuildingPlan(def, 7, 5, 7, 120, Map.of(PLANKS, 60, COBBLE, 40, DOOR, 1, TORCH, 4, GLASS, 4),
                Set.of(TABLE), beds, 27, Set.of());
    }

    static WorldSim world(long seed, BuildingPlan... plans) {
        List<Key> jobs = List.of(GATHERER, BUILDER, ENGINEER, FARMER, HERDER, COOK, HAULER);
        Definitions defs = Definitions.builder()
                .species(new SpeciesDef(GOBLIN, true, 300, Map.of(), jobs, Optional.empty(), 9))
                .faction(new FactionDef(MOSSFANG_CLAN, "Clã", Optional.empty(), List.of(GOBLIN), List.of(), FactionValues.DEFAULT))
                .profession(new ProfessionDef(GATHERER, WorkKind.GATHER, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(HAULER, WorkKind.HAUL, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(BUILDER, WorkKind.BUILD, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(ENGINEER, WorkKind.CRAFT, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(FARMER, WorkKind.FARM, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(HERDER, WorkKind.HERD, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(COOK, WorkKind.COOK, Schedule.DEFAULT, false))
                .build();
        WorldSim w = new WorldSim(defs, SimConfig.DEFAULT, WorldData.fresh(seed), new BudgetScheduler());
        w.setCatalog(CATALOG);
        w.setFoodBook(BOOK);
        List<dev.aetherfall.lwe.sim.economy.GatherDef> g = new java.util.ArrayList<>(GATHER);
        g.add(new dev.aetherfall.lwe.sim.economy.GatherDef(Key.lwe("sand"), SAND, 12, 64, false, false, List.of(), 0));
        g.add(new dev.aetherfall.lwe.sim.economy.GatherDef(Key.lwe("coal"), COAL, 1.5f, 1, true, false, List.of(), 16));
        w.setGatherables(g);
        w.setBlueprints(new Blueprints(List.of(plans), RECIPES));
        return w;
    }

    static Settlement village(WorldSim w, Survey survey) {
        Settlement s = settlement(w, "Toca", MOSSFANG_CLAN, 0, 0);
        s.setSurvey(survey);
        Key[] jobs = {GATHERER, GATHERER, GATHERER, GATHERER, BUILDER, ENGINEER, FARMER, FARMER, HERDER, COOK};
        for (int i = 0; i < jobs.length; i++) assertTrue(w.assignProfession(resident(w, s, "g" + i, GOBLIN), jobs[i]));
        w.foundingKit(s, BREAD, 10, 0);
        return s;
    }

    static final Survey FOREST_BEACH = new Survey(0, Map.of(Key.lwe("wood"), 300, Key.lwe("sand"), 200), Map.of(COW, 6, HEN, 6), 25);

    @Test
    void aVillageBuildsItsFirstHouseFromScratch() {
        WorldSim w = world(21, hut(2));
        Settlement s = village(w, FOREST_BEACH);
        int day = 0;
        for (; day < 20 && w.beds(s) == 0; day++)
            run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
        Building b = s.buildings().get(0);
        System.out.println("casa pronta no dia " + day + "; profissões " + s.residentList().stream()
                .map(id -> w.personas().get(id).orElseThrow().profession().map(Key::path).orElse("-")).sorted().toList()
                + "; estoque " + s.stockpile().asMap() + "; estações " + s.farm().stations());
        assertEquals(Building.Stage.DONE, b.stage(), "a casa ficou pronta em " + day + " dias: " + b.done() + "/" + b.steps()
                + " entregue " + b.delivered() + " estoque " + s.stockpile().asMap());
        // A próxima casa começa logo depois da primeira (no mesmo dia), então pode já haver mais camas.
        assertTrue(w.beds(s) >= 2, "camas: " + w.beds(s));
        assertTrue(s.farm().stations().contains(mc("furnace")), "fizeram e instalaram uma fornalha para o vidro");
        assertEquals(4, b.delivered().get(GLASS), "o vidro veio da areia, na fornalha");
        assertEquals(List.of(), s.ledger().reconcile(s.stockpile()), "todo material passou pelo livro-caixa");
        assertTrue(s.ledger().total(StockReason.BUILT) < 0, "o material saiu do estoque para a obra");
        assertTrue(s.stockpile().slots() > Settlement.DEFAULT_STOCKPILE_SLOTS, "o baú da casa aumentou o estoque");
        assertTrue(b.x() * b.x() + b.z() * b.z() > 25, "o lote fica fora da praça");
    }

    /** A9: com todo o material no estoque, uma casa pequena fica pronta em até 1 dia de jogo. */
    @Test
    void aSmallHouseWithMaterialInStockIsDoneInOneDay() {
        WorldSim w = world(22, hut(2));
        Settlement s = village(w, FOREST_BEACH);
        w.stockIn(s, PLANKS, 60, StockReason.ADMIN, 0);
        w.stockIn(s, COBBLE, 40, StockReason.ADMIN, 0);
        w.stockIn(s, DOOR, 1, StockReason.ADMIN, 0);
        w.stockIn(s, TORCH, 4, StockReason.ADMIN, 0);
        w.stockIn(s, GLASS, 4, StockReason.ADMIN, 0);
        long hour = SimTime.TICKS_PER_DAY / 24, t = 0;
        for (; t < 3 * SimTime.TICKS_PER_DAY && w.beds(s) == 0; t += hour) run(w, t, t + hour - 1);
        System.out.println("casa pequena com material: pronta em " + (t / hour) + " h");
        assertTrue(w.beds(s) > 0, "a casa não ficou pronta em 3 dias");
        assertTrue(t <= SimTime.TICKS_PER_DAY, "a casa levou " + (t / hour) + " h (meta: até 24 h)");
    }

    @Test
    void theFarmPlantsWheatWhenABuildingAsksForHay() {
        Key hay = mc("hay_block");
        BuildingDef def = new BuildingDef(Key.lwe("barn"), BuildingFunction.HOUSING, mc("village/barn"), List.of(), 0);
        BuildingPlan barn = new BuildingPlan(def, 7, 5, 7, 60, Map.of(PLANKS, 20, hay, 3), Set.of(TABLE), 2, 27, Set.of());
        WorldSim w = world(33, barn);
        w.setBlueprints(new Blueprints(List.of(barn), new java.util.ArrayList<>(RECIPES) {{
            add(new CookRecipe(Key.lwe("hay"), List.of(new CookRecipe.Ingredient(List.of(FoodEconomyTest.WHEAT), 9)), hay, 1, TABLE));
        }}));
        Settlement s = village(w, FOREST_BEACH);
        s.stockpile().remove(FoodEconomyTest.WHEAT, s.stockpile().count(FoodEconomyTest.WHEAT));
        // Comida de sobra (como no vilarejo do jogo): a fazenda não precisa plantar para comer.
        s.stockpile().add(CARROT, 600);
        for (int day = 0; day < 30 && !s.buildings().stream().anyMatch(b -> b.stage() == Building.Stage.DONE); day++)
            run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
        Building b = s.buildings().get(0);
        assertEquals(Building.Stage.DONE, b.stage(), "o celeiro esperou o feno: " + b.done() + "/" + b.steps()
                + " entregue " + b.delivered() + " estoque " + s.stockpile().asMap() + " lavouras " + s.farm().fields().stream()
                .map(f -> f.crop().path() + "x" + f.plots()).toList());
        assertEquals(3, b.delivered().get(hay), "o feno veio do trigo plantado");
    }

    @Test
    void noWoodNoWoodenHouse() {
        WorldSim w = world(22, hut(2));
        Settlement s = village(w, new Survey(0, Map.of(Key.lwe("sand"), 200), Map.of(), 25)); // deserto
        run(w, 0, 3 * SimTime.TICKS_PER_DAY);
        assertTrue(s.buildings().isEmpty(), "sem árvores na região, não planejam casa de madeira");
    }

    @Test
    void buildingsSurviveSaveAndLoad() {
        WorldSim w = world(23, hut(2));
        Settlement s = village(w, FOREST_BEACH);
        run(w, 0, 2 * SimTime.TICKS_PER_DAY);
        assertFalse(s.buildings().isEmpty(), "planejaram uma obra");
        s.buildings().get(0).site(64);
        s.buildings().get(0).markPlaced(s.buildings().get(0).done() / 2);
        s.buildings().get(0).block("teste");
        var json = Settlement.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        Settlement back = Settlement.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        Building a = s.buildings().get(0), b = back.buildings().get(0);
        assertEquals(a.id(), b.id());
        assertEquals(a.done(), b.done());
        assertEquals(a.delivered(), b.delivered());
        assertEquals(a.stage(), b.stage());
        assertEquals(a.y(), b.y());
        assertEquals(a.placed(), b.placed());
        assertEquals("teste", b.blocked());
    }

    @Test
    void aBadLotMovesTheBuildingElsewhere() {
        WorldSim w = world(24, hut(2));
        Settlement s = village(w, FOREST_BEACH);
        run(w, 0, 2 * SimTime.TICKS_PER_DAY);
        Building b = s.buildings().get(0);
        int x0 = b.x(), z0 = b.z();
        // O lado do jogo diz que só os lotes a leste do centro servem (o resto é morro, árvore, água...).
        double cx = s.center().x();
        assertTrue(w.relocate(s, b, (ox, oz, wd, d, r) -> ox > cx + 6, "árvore no lote"));
        assertTrue(b.x() > cx + 6 && (b.x() != x0 || b.z() != z0), "mudou para um lote aprovado: " + b.x() + ", " + b.z());
        assertFalse(b.sited(), "a altura do lote novo é decidida de novo");
        for (Building o : s.buildings()) if (o != b) assertFalse(o.overlaps(b.x(), b.z(), b.sizeX(), b.sizeZ(), 0));
        // Nenhum lote serve: a obra fica parada com o motivo, sem sumir.
        assertFalse(w.relocate(s, b, (ox, oz, wd, d, r) -> false, "água no lote"));
        assertTrue(b.blocked().startsWith("água no lote"));
        // Depois de pôr o primeiro bloco no mundo, a obra não muda mais de lugar.
        b.site(64);
        b.markPlaced(1);
        int xb = b.x();
        assertFalse(w.relocate(s, b, (ox, oz, wd, d, r) -> true, "teste"));
        assertEquals(xb, b.x());
    }

    @Test
    void buildersFetchWoodThemselvesWhenTheGatherersAreGone() {
        // Como no vilarejo de teste: os coletores morreram e sobraram 2 construtores e 2 lavradores.
        WorldSim w = world(23, hut(2));
        Settlement s = settlement(w, "Sem Coletor", MOSSFANG_CLAN, 0, 0);
        s.setSurvey(FOREST_BEACH);
        Key[] jobs = {BUILDER, BUILDER, FARMER, FARMER};
        for (int i = 0; i < jobs.length; i++) assertTrue(w.assignProfession(resident(w, s, "b" + i, GOBLIN), jobs[i]));
        w.foundingKit(s, BREAD, 12, 0);
        run(w, 0, SimTime.TICKS_PER_DAY);
        for (int d = 1; d < 4 && s.buildings().isEmpty(); d++)
            run(w, (long) d * SimTime.TICKS_PER_DAY + 1, (long) (d + 1) * SimTime.TICKS_PER_DAY);
        assertFalse(s.buildings().isEmpty(), "planejaram a primeira casa");
        Building b = s.buildings().get(0);
        Persona builder = s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.profession().filter(BUILDER::equals).isPresent()).findFirst().orElseThrow();
        for (int day = 1; day < 8 && b.delivered().getOrDefault(PLANKS, 0) < 60; day++)
            run(w, (long) day * SimTime.TICKS_PER_DAY + 1, (long) (day + 1) * SimTime.TICKS_PER_DAY);
        assertEquals(60, b.delivered().getOrDefault(PLANKS, 0), "a madeira da casa chegou sem coletor: entregue " + b.delivered()
                + " estoque " + s.stockpile().asMap());
        assertEquals(builder.profession(), w.personas().get(builder.id()).orElseThrow().profession(), "o construtor segue construtor");
    }

    @Test
    void buildersGoMiningWhenTheHouseWaitsForStone() {
        // Vilarejo de teste 2: sem coletor, a casa esperava pedra para sempre. Aqui só há construtores,
        // então o grupo de mineração só sai se eles próprios forem.
        WorldSim w = world(31, hut(2));
        List<dev.aetherfall.lwe.sim.economy.GatherDef> g = new java.util.ArrayList<>(w.gatherables());
        g.removeIf(d -> d.item().equals(COBBLE));
        g.add(new dev.aetherfall.lwe.sim.economy.GatherDef(Key.lwe("stone"), COBBLE, 10, 1, true, false, List.of(), 0, 0f, 0, true)); // só a obra pede pedra
        w.setGatherables(g);
        // Cada um traz pouco (5 pedras), para a obra precisar de várias idas; sem monstros na mina.
        w.mining().setConfig(new dev.aetherfall.lwe.sim.work.MiningConfig(true, 3, 6f, 150, 160, 0f, 5));
        Settlement s = settlement(w, "Sem Pedra", MOSSFANG_CLAN, 0, 0);
        s.setSurvey(FOREST_BEACH);
        Key[] jobs = {BUILDER, BUILDER};
        for (int i = 0; i < jobs.length; i++) assertTrue(w.assignProfession(resident(w, s, "m" + i, GOBLIN), jobs[i]));
        w.foundingKit(s, BREAD, 12, 0);
        java.util.List<java.util.UUID> miners = new java.util.ArrayList<>();
        w.bus().subscribe(dev.aetherfall.lwe.sim.world.SimEvents.ExpeditionLeft.class, ev ->
                w.mining().book().get(ev.expedition()).ifPresent(e -> miners.addAll(e.workers())));
        long t = 0, hour = SimTime.TICKS_PER_DAY / 24;
        for (; t < 4 * SimTime.TICKS_PER_DAY && s.buildings().isEmpty(); t += hour) run(w, t, t + hour - 1);
        assertFalse(s.buildings().isEmpty(), "planejaram a primeira casa");
        // A reserva do acampamento já pode ter mandado um grupo antes da obra: espera ele voltar.
        for (; t < 6 * SimTime.TICKS_PER_DAY && w.mining().book().from(s.id()).isPresent(); t += hour) run(w, t, t + hour - 1);
        assertTrue(w.mining().buildingWaitsForMined(s), "a casa pede pedra e não há no estoque: demanda " + w.demandOf(s));
        miners.clear();
        Building b = s.buildings().get(0);
        for (; t < 30 * SimTime.TICKS_PER_DAY && b.stage() != Building.Stage.DONE; t += hour) run(w, t, t + hour - 1);
        assertEquals(Building.Stage.DONE, b.stage(), "a casa ficou pronta só com pedra minerada: entregue " + b.delivered());
        assertFalse(miners.isEmpty(), "com a obra esperando pedra, os construtores foram minerar");
        assertTrue(b.remaining().isEmpty(), "a primeira casa não pede mais pedra (a próxima obra já pode pedir)");
    }

    /** A casa parada no fim esperando uma porta continua pedindo a porta: os artesãos fazem e ela fica pronta. */
    @Test
    void aParkedBuildingStillAsksForWhatItLacks() {
        BuildingPlan h = hut(2);
        WorldSim w = world(42, new BuildingPlan(h.def(), 7, 5, 7, 120, h.materials(), h.stations(), 2, 27, Set.of(), 90));
        Settlement s = settlement(w, "Porta", MOSSFANG_CLAN, 0, 0);
        Building stuck = new Building(java.util.UUID.randomUUID(), Key.lwe("hut"), 0, 64, 0, 0, 7, 7, 120, 118,
                Map.of(DOOR, 1), Map.of(), Building.Stage.BUILDING, 0);
        stuck.parked(true);
        s.buildings().add(stuck);
        s.buildings().add(new Building(java.util.UUID.randomUUID(), Key.lwe("hut"), 20, 64, 0, 0, 7, 7, 120, 0,
                Map.of(COBBLE, 40), Map.of(), Building.Stage.PLANNED, 0));
        var demand = w.demandOf(s);
        assertTrue(demand.getOrDefault(DOOR, 0) >= 1, "a porta da casa parada continua no pedido: " + demand);
        assertTrue(demand.getOrDefault(COBBLE, 0) >= 40, "e a obra da vez também: " + demand);
    }

    @Test
    void aUsableBuildingStuckOnMaterialGoesToTheBackOfTheQueue() {
        // Vilarejo de teste 6: o armeiro, já de pé, esperou 2 barras de ferro e a Vila parou de crescer.
        BuildingPlan h = hut(2);
        WorldSim w = world(41, new BuildingPlan(h.def(), 7, 5, 7, 120, h.materials(), h.stations(), 2, 27, Set.of(), 90));
        Settlement s = settlement(w, "Fila", MOSSFANG_CLAN, 0, 0);
        Building stuck = new Building(java.util.UUID.randomUUID(), Key.lwe("hut"), 0, 64, 0, 0, 7, 7, 120, 100,
                Map.of(COBBLE, 40), Map.of(), Building.Stage.BUILDING, 0);
        s.buildings().add(stuck);
        w.parkStalled(s, 0);
        assertFalse(stuck.parked(), "acabou de parar");
        w.parkStalled(s, WorldSim.PARK_AFTER_DAYS * SimTime.TICKS_PER_DAY);
        assertTrue(stuck.parked(), "usável e parada há 2 dias: fim da fila");
        assertEquals(Optional.of(stuck), s.activeBuilding(), "sem outra obra, continua sendo a da vez");

        Building next = new Building(java.util.UUID.randomUUID(), Key.lwe("hut"), 20, 64, 0, 0, 7, 7, 120, 0,
                Map.of(PLANKS, 60), Map.of(), Building.Stage.PLANNED, 0);
        s.buildings().add(next);
        assertEquals(Optional.of(next), s.activeBuilding(), "a obra nova passa na frente");

        w.stockIn(s, COBBLE, 40, StockReason.ADMIN, 0);
        w.parkStalled(s, (WorldSim.PARK_AFTER_DAYS + 1) * SimTime.TICKS_PER_DAY);
        assertFalse(stuck.parked(), "o material chegou: volta para a frente");

        Building fresh = new Building(java.util.UUID.randomUUID(), Key.lwe("hut"), 40, 64, 0, 0, 7, 7, 120, 10,
                Map.of(COBBLE, 40), Map.of(), Building.Stage.BUILDING, 0);
        s.buildings().add(fresh);
        w.parkStalled(s, 0);
        w.parkStalled(s, 10 * SimTime.TICKS_PER_DAY);
        assertFalse(fresh.parked(), "obra que ainda não dá para usar nunca vai para o fim da fila");
    }

    /** Item 1.4: o tempo que a obra está parada vai no save; reiniciar o servidor todo dia não zera a contagem. */
    @Test
    void stalledDaysSurviveSaveAndLoad() {
        BuildingPlan h = hut(2);
        WorldSim w = world(41, new BuildingPlan(h.def(), 7, 5, 7, 120, h.materials(), h.stations(), 2, 27, Set.of(), 90));
        Settlement s = settlement(w, "Reinicio", MOSSFANG_CLAN, 0, 0);
        Building stuck = new Building(java.util.UUID.randomUUID(), Key.lwe("hut"), 0, 64, 0, 0, 7, 7, 120, 100,
                Map.of(COBBLE, 40), Map.of(), Building.Stage.BUILDING, 0);
        s.buildings().add(stuck);
        long day = SimTime.TICKS_PER_DAY;
        w.parkStalled(s, 0);
        w.parkStalled(s, day);
        assertFalse(stuck.parked(), "1 dia parada ainda não basta");

        // "Reinicia": salva e carrega a vila, e um mundo novo (sem memória nenhuma) continua do save.
        var json = Settlement.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        Settlement back = Settlement.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        Building loaded = back.buildings().get(0);
        assertEquals(stuck.progressSince(), loaded.progressSince(), "desde quando está parada veio do save");
        assertEquals(stuck.progressSig(), loaded.progressSig());

        WorldSim w2 = world(41, new BuildingPlan(h.def(), 7, 5, 7, 120, h.materials(), h.stations(), 2, 27, Set.of(), 90));
        w2.parkStalled(back, WorldSim.PARK_AFTER_DAYS * day);
        assertTrue(loaded.parked(), "o segundo dia somou com o primeiro, mesmo depois de reiniciar");

        // Save antigo (sem os campos novos) carrega e a contagem começa na primeira olhada.
        var old = json.getAsJsonObject().deepCopy();
        old.getAsJsonArray("buildings").get(0).getAsJsonObject().remove("progress_sig");
        old.getAsJsonArray("buildings").get(0).getAsJsonObject().remove("progress_since");
        Settlement legacy = Settlement.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, old).getOrThrow();
        assertEquals(Building.NO_PROGRESS, legacy.buildings().get(0).progressSig(), "save antigo: sem contagem");
    }

    /**
     * Pack real: a tábua de abeto aceita qualquer tronco da tag, e outro mod (Dense Trees) põe o tronco dele
     * na frente. A vila escolhe o tronco que existe na região, senão nunca começava casa nenhuma.
     */
    @Test
    void theRecipePicksTheLogThatGrowsHere() {
        Key dense = Key.of("densetrees", "dense_oak_log");
        List<CookRecipe> recipes = new java.util.ArrayList<>(RECIPES);
        recipes.set(0, new CookRecipe(Key.lwe("planks"), List.of(new CookRecipe.Ingredient(List.of(dense, LOG), 1)), PLANKS, 4, TABLE));
        WorldSim w = world(22, hut(2));
        w.setBlueprints(new Blueprints(List.of(hut(2)), recipes));
        List<dev.aetherfall.lwe.sim.economy.GatherDef> g = new java.util.ArrayList<>(w.gatherables());
        g.add(new dev.aetherfall.lwe.sim.economy.GatherDef(Key.lwe("dense_wood"), dense, 6, 64, false, false, List.of(), 0));
        w.setGatherables(g);
        Settlement s = village(w, FOREST_BEACH);
        var out = w.blueprints().expand(Map.of(PLANKS, 8), k -> 0, k -> k.equals(dense) || k.equals(LOG), k -> k.equals(LOG));
        assertEquals(2, out.get(LOG), "tábua do tronco que existe: " + out);
        assertNull(out.get(dense));
        assertTrue(w.planBuilding(s, 0, new java.util.SplittableRandom(1)).isPresent(), "planeja a casa: " + w.nextBuildingStatus(s));
    }

    /** Depósito cheio de pedregulho minerado: a vila joga a sobra fora e o tronco da obra volta a caber. */
    @Test
    void aFullStockpileThrowsAwaySurplusRockSoTheHouseCanGetLogs() {
        WorldSim w = world(23, hut(2));
        Settlement s = village(w, FOREST_BEACH);
        int slots = s.stockpile().slots();
        w.stockIn(s, COBBLE, slots * 64, dev.aetherfall.lwe.sim.economy.StockReason.ADMIN, 0);
        assertEquals(slots, s.stockpile().usedSlots(), "cheio");
        assertEquals(0, s.stockpile().room(LOG), "não cabe tronco");
        int freed = w.makeRoom(s, 0);
        assertTrue(freed > 0 && s.stockpile().room(LOG) > 0, "abriu espaço: " + freed);
        assertTrue(s.stockpile().count(COBBLE) >= WorldSim.KEEP_EXTRA, "guardou um pouco de pedregulho");
        assertEquals(s.stockpile().count(BREAD) > 0, true, "comida não sai");
        assertEquals(0, w.makeRoom(s, 0), "com espaço, não joga mais nada fora");
    }

    /**
     * Depósito cheio de pilhas pequenas (galhos, terra, troncos de outra madeira) e a casa sem tronco: o galho vira
     * tronco ao entrar, e a vila joga fora pilhas inteiras do que ninguém pede até o tronco caber (teste no pack,
     * 2026-12-17: Vau das Pedras parada com 27/27 pilhas).
     */
    @Test
    void aStockpileFullOfSmallStacksMakesRoomForTheHouseLogs() {
        WorldSim w = world(24, hut(2));
        var gs = new java.util.ArrayList<>(w.gatherables());
        gs.replaceAll(g -> g.item().equals(LOG) ? g.withBlocks(List.of("dtx:oak_branch")) : g);
        w.setGatherables(gs);
        Settlement s = village(w, FOREST_BEACH);
        w.stockIn(s, Key.of("dtx", "oak_branch"), 5, dev.aetherfall.lwe.sim.economy.StockReason.GATHERED, 0);
        assertEquals(0, s.stockpile().count(Key.of("dtx", "oak_branch")), "galho entra como tronco");
        assertEquals(5, s.stockpile().count(LOG));
        s.stockpile().remove(LOG, 5);
        assertTrue(w.planBuilding(s, 0, new java.util.SplittableRandom(1)).isPresent(), w.nextBuildingStatus(s));
        for (int i = 0; s.stockpile().usedSlots() < s.stockpile().slots(); i++)
            s.stockpile().add(Key.of("dtx", "junk" + i + "_branch"), 3);
        assertEquals(0, s.stockpile().room(LOG), "cheio: não cabe tronco");
        assertTrue(w.makeRoom(s, 0) > 0, "jogou pilhas fora");
        assertTrue(s.stockpile().room(LOG) > 0, "agora cabe tronco");
        assertTrue(s.stockpile().slots() - s.stockpile().usedSlots() > WorldSim.MIN_FREE_SLOTS, "a coleta volta a andar");
        assertTrue(s.stockpile().count(BREAD) > 0, "comida não sai");
    }

    @Test
    void aBuildingWithNoGoodLotIsUndoneAndItsMaterialComesBack() {
        WorldSim w = world(29, hut(2));
        Settlement s = settlement(w, "Morro", MOSSFANG_CLAN, 0, 0);
        s.setSurvey(FOREST_BEACH);
        Key[] jobs = {BUILDER, BUILDER, FARMER, FARMER};
        for (int i = 0; i < jobs.length; i++) assertTrue(w.assignProfession(resident(w, s, "m" + i, GOBLIN), jobs[i]));
        w.foundingKit(s, BREAD, 12, 0);
        for (int d = 0; d < 4 && s.buildings().isEmpty(); d++)
            run(w, (long) d * SimTime.TICKS_PER_DAY + (d == 0 ? 0 : 1), (long) (d + 1) * SimTime.TICKS_PER_DAY);
        assertFalse(s.buildings().isEmpty(), "planejaram a primeira casa");
        Building b = s.buildings().get(0);
        for (int day = 4; day < 9 && b.delivered().getOrDefault(PLANKS, 0) == 0; day++)
            run(w, (long) day * SimTime.TICKS_PER_DAY + 1, (long) (day + 1) * SimTime.TICKS_PER_DAY);
        int sent = b.delivered().getOrDefault(PLANKS, 0);
        assertTrue(sent > 0, "chegou madeira ao canteiro");
        int before = s.stockpile().count(PLANKS);
        int bx = b.x(), bz = b.z(), bw = b.sizeX(), bd = b.sizeZ();
        assertFalse(w.relocate(s, b, (ox, oz, ww, dd, r) -> false, "morro", 10 * SimTime.TICKS_PER_DAY));
        assertFalse(s.buildings().contains(b), "a obra sem lote bom foi desfeita");
        assertEquals(before + sent, s.stockpile().count(PLANKS), "a madeira entregue voltou ao estoque");
        assertTrue(w.badLot(s, bx, bz, bw, bd), "o lote recusado fica marcado");
        var again = w.planBuilding(s, 10 * SimTime.TICKS_PER_DAY, new java.util.SplittableRandom(3));
        again.ifPresent(n -> assertFalse(n.overlaps(bx, bz, bw, bd, 0), "a obra nova não volta ao lote recusado"));
    }

    /** A bancada aceita tábua de qualquer madeira: sem carvalho na região, sai da tábua da madeira que existe. */
    @Test
    void aTagIngredientUsesTheWoodThatGrowsHere() {
        Key oakLog = Key.of("minecraft", "oak_log"), oakPl = Key.of("minecraft", "oak_planks");
        Key jLog = Key.of("minecraft", "jungle_log"), jPl = Key.of("minecraft", "jungle_planks");
        Key table = Key.of("minecraft", "crafting_table");
        List<CookRecipe> recipes = List.of(
                new CookRecipe(Key.lwe("oak_planks"), List.of(new CookRecipe.Ingredient(List.of(oakLog), 1)), oakPl, 4, TABLE),
                new CookRecipe(Key.lwe("jungle_planks"), List.of(new CookRecipe.Ingredient(List.of(jLog), 1)), jPl, 4, TABLE),
                new CookRecipe(Key.lwe("table"), List.of(new CookRecipe.Ingredient(List.of(oakPl, jPl), 4)), table, 1, TABLE));
        var bp = new Blueprints(List.of(hut(2)), recipes);
        var out = bp.expand(Map.of(table, 1), k -> 0, k -> k.equals(oakLog) || k.equals(jLog), k -> k.equals(jLog));
        assertEquals(1, out.get(jLog), "bancada da tábua da selva: " + out);
        assertNull(out.get(oakLog), "nada de carvalho: " + out);
    }
}
