package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.build.Blueprints;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.sim.economy.Survey;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static dev.aetherfall.lwe.sim.ConstructionTest.*;
import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** A aldeia constrói com a madeira que tem em volta: numa floresta de abeto, a casa sai de abeto. */
class RegionalWoodTest {
    static final Key SPRUCE_LOG = mc("spruce_log"), SPRUCE_PLANKS = mc("spruce_planks"), SPRUCE_DOOR = mc("spruce_door");
    static final Key TABLE = mc("crafting_table");

    static WorldSim spruceWorld(long seed, boolean palette) {
        BuildingDef def = new BuildingDef(Key.lwe("cabin"), BuildingFunction.HOUSING, mc("village/cabin"), List.of(), 0);
        BuildingPlan cabin = new BuildingPlan(def, 7, 5, 7, 80, Map.of(PLANKS, 60, DOOR, 1), Set.of(TABLE), 2, 27, Set.of());
        WorldSim w = world(seed, cabin);
        List<GatherDef> g = new ArrayList<>(w.gatherables());
        // carvalho e abeto com reposição limitada (como a madeira de verdade no jogo)
        g.removeIf(x -> x.item().equals(LOG));
        g.add(new GatherDef(Key.lwe("oak"), LOG, 6, 64, false, false, List.of(), 0, 0.05f));
        g.add(new GatherDef(Key.lwe("spruce"), SPRUCE_LOG, 6, 64, false, false, List.of(), 0, 0.05f));
        w.setGatherables(g);
        List<CookRecipe> recipes = new ArrayList<>(RECIPES);
        recipes.add(new CookRecipe(Key.lwe("spruce_planks"), List.of(new CookRecipe.Ingredient(List.of(SPRUCE_LOG), 1)), SPRUCE_PLANKS, 4, TABLE));
        recipes.add(new CookRecipe(Key.lwe("spruce_door"), List.of(new CookRecipe.Ingredient(List.of(SPRUCE_PLANKS), 6)), SPRUCE_DOOR, 3, TABLE));
        Map<Key, Map<Key, Key>> woods = palette ? Map.of(SPRUCE_LOG, Map.of(PLANKS, SPRUCE_PLANKS, DOOR, SPRUCE_DOOR)) : Map.of();
        w.setBlueprints(new Blueprints(List.of(cabin), recipes, woods));
        return w;
    }

    static final Survey TAIGA = new Survey(0, Map.of(Key.lwe("spruce"), 400, Key.lwe("oak"), 20), Map.of(COW, 6, HEN, 6), 25);

    @Test
    void aSpruceForestVillageBuildsWithSpruce() {
        WorldSim w = spruceWorld(41, true);
        Settlement s = village(w, TAIGA);
        assertEquals(Optional.of(SPRUCE_LOG), w.regionalWood(s));
        for (int day = 0; day < 20 && w.beds(s) == 0; day++)
            run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
        Building b = s.buildings().get(0);
        assertEquals(Building.Stage.DONE, b.stage(), "a cabana ficou pronta: " + b.done() + "/" + b.steps() + " " + b.delivered());
        assertEquals(Optional.of(SPRUCE_LOG), b.wood());
        assertEquals(60, b.delivered().get(SPRUCE_PLANKS), "tábuas de abeto no lugar das de carvalho");
        assertEquals(1, b.delivered().get(SPRUCE_DOOR));
        assertNull(b.delivered().get(PLANKS), "nenhuma tábua de carvalho: " + b.delivered());
        s.setTier(dev.aetherfall.lwe.sim.settlement.SettlementTier.HAMLET); // o acampamento não guarda reserva
        assertTrue(w.villages().suppliesFor(s).containsKey(SPRUCE_LOG), "a reserva da vila guarda abeto: " + w.villages().suppliesFor(s));
        assertFalse(w.villages().suppliesFor(s).containsKey(LOG));
    }

    @Test
    void withoutAPaletteTheyKeepOak() {
        WorldSim w = spruceWorld(42, false);
        Settlement s = village(w, TAIGA);
        assertEquals(Optional.empty(), w.regionalWood(s), "sem paleta para abeto, fica carvalho");
    }

    @Test
    void anOakForestStaysOak() {
        WorldSim w = spruceWorld(43, true);
        Settlement s = village(w, new Survey(0, Map.of(Key.lwe("oak"), 400, Key.lwe("spruce"), 10), Map.of(), 25));
        assertEquals(Optional.empty(), w.regionalWood(s));
    }

    @Test
    void theWoodIsSaved() {
        WorldSim w = spruceWorld(44, true);
        Settlement s = village(w, TAIGA);
        run(w, 0, 2 * SimTime.TICKS_PER_DAY);
        assertFalse(s.buildings().isEmpty());
        var json = Settlement.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        Settlement back = Settlement.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Optional.of(SPRUCE_LOG), back.buildings().get(0).wood());
    }

    /** Obra de carvalho começada quando havia carvalho no estoque: sem carvalho na mata, o resto sai de abeto. */
    @Test
    void anOakBuildingStuckWithoutOakFinishesInTheLocalWood() {
        WorldSim w = spruceWorld(44, true);
        Settlement s = village(w, new Survey(0, Map.of(Key.lwe("spruce"), 400), Map.of(COW, 6, HEN, 6), 25));
        var plan = w.blueprints().plan(Key.lwe("cabin")).orElseThrow();
        Building b = Building.planned(java.util.UUID.randomUUID(), plan, 10, 10, 0, 0);
        s.buildings().add(b);
        assertTrue(w.rewoodIfStuck(s, b, plan), "parada sem carvalho na região: troca a madeira");
        assertEquals(Optional.of(SPRUCE_LOG), b.wood());
        assertEquals(60, b.remaining().get(SPRUCE_PLANKS), "o que falta agora é de abeto: " + b.remaining());
        assertNull(b.remaining().get(PLANKS));
        assertFalse(w.rewoodIfStuck(s, b, plan), "com abeto em volta, não troca de novo");
        // O abeto acabou e sobrou carvalho no estoque: o resto volta ao carvalho guardado.
        s.setSurvey(new Survey(0, Map.of(), Map.of(COW, 6, HEN, 6), 25));
        w.stockIn(s, LOG, 40, dev.aetherfall.lwe.sim.economy.StockReason.ADMIN, 0);
        assertTrue(w.rewoodIfStuck(s, b, plan), "usa o carvalho que tem");
        assertEquals(Optional.empty(), b.wood());
        assertEquals(60, b.remaining().get(PLANKS), "falta tábua de carvalho: " + b.remaining());
    }

    /**
     * Obra de abeto numa mata que quase não tem abeto (a região dá 1 por dia e faltam dezenas): o resto sai da madeira
     * farta, sem esperar semanas (teste no pack, 2026-12-17: casa taiga parada em Vau das Pedras).
     */
    @Test
    void aBuildingWaitingForAScarceWoodSwitchesToThePlentifulOne() {
        WorldSim w = spruceWorld(45, true);
        Settlement s = village(w, new Survey(0, Map.of(Key.lwe("spruce"), 400), Map.of(COW, 6, HEN, 6), 25));
        var plan = w.blueprints().plan(Key.lwe("cabin")).orElseThrow();
        Building b = Building.planned(java.util.UUID.randomUUID(), plan, 10, 10, 0, 0);
        s.buildings().add(b);
        assertTrue(w.rewoodIfStuck(s, b, plan));
        assertEquals(Optional.of(SPRUCE_LOG), b.wood(), "começou de abeto");
        assertFalse(w.rewoodIfStuck(s, b, plan), "com abeto farto, fica");
        // A mata de abeto quase acabou; carvalho sobra.
        s.setSurvey(new Survey(0, Map.of(Key.lwe("spruce"), 2, Key.lwe("oak"), 400), Map.of(COW, 6, HEN, 6), 25));
        assertTrue(w.rewoodIfStuck(s, b, plan), "abeto escasso demais: troca");
        assertEquals(Optional.empty(), b.wood(), "agora de carvalho");
        assertEquals(60, b.remaining().get(PLANKS), "falta tábua de carvalho: " + b.remaining());
        assertNull(b.remaining().get(SPRUCE_PLANKS));
    }
}
