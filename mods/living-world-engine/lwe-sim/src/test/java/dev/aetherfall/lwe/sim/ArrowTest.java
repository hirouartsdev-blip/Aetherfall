package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static dev.aetherfall.lwe.sim.ConstructionTest.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Item 3.7: a reserva de flechas da aldeia é fabricada no estoque (pedra-de-fogo, graveto e pena). */
class ArrowTest {
    static final Key ARROW = mc("arrow"), FLINT = mc("flint"), FEATHER = mc("feather");

    @Test
    void theHamletCraftsItsArrowReserve() {
        WorldSim w = ConstructionTest.world(31);
        List<CookRecipe> recipes = new ArrayList<>(RECIPES);
        recipes.add(new CookRecipe(Key.lwe("arrow"), List.of(new CookRecipe.Ingredient(List.of(FLINT), 1),
                new CookRecipe.Ingredient(List.of(STICK), 1), new CookRecipe.Ingredient(List.of(FEATHER), 1)), ARROW, 4, TABLE));
        w.setBlueprints(new dev.aetherfall.lwe.sim.build.Blueprints(List.of(), recipes));
        Settlement s = ConstructionTest.village(w, FOREST_BEACH);
        s.setTier(SettlementTier.HAMLET);
        s.farm().addStation(TABLE);
        assertTrue(w.demandOf(s).containsKey(FLINT), "a falta de flechas vira pedido de pedra-de-fogo: " + w.demandOf(s) + " supplies=" + w.villages().suppliesFor(s) + " tier=" + s.tier());
        w.stockIn(s, FLINT, 4, StockReason.ADMIN, 0);
        w.stockIn(s, FEATHER, 4, StockReason.ADMIN, 0);
        w.stockIn(s, LOG, 10, StockReason.ADMIN, 0);
        for (int day = 0; day < 2; day++) run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
        assertEquals(16, s.stockpile().count(ARROW), "fizeram as 16 flechas da reserva: " + s.stockpile().asMap());
    }
}
