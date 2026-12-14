package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.caravan.Caravan;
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

/** Reserva para as naves: a vila grande queima madeira em carvão vegetal; caravana traz carvão a quem falta. */
class PortReserveTest {
    static final Key CHARCOAL = mc("charcoal"), COAL_ORE = mc("coal");

    @Test
    void aTownBurnsLogsIntoCharcoalForItsShips() {
        WorldSim w = ConstructionTest.world(41);
        List<CookRecipe> recipes = new ArrayList<>(RECIPES);
        recipes.add(new CookRecipe(Key.lwe("charcoal"), List.of(new CookRecipe.Ingredient(List.of(LOG), 1)), CHARCOAL, 1, FURNACE));
        w.setBlueprints(new dev.aetherfall.lwe.sim.build.Blueprints(List.of(), recipes));
        Settlement s = ConstructionTest.village(w, FOREST_BEACH);
        s.setTier(SettlementTier.VILLAGE);
        s.farm().addStation(TABLE);
        s.farm().addStation(FURNACE);
        assertTrue(w.demandOf(s).containsKey(CHARCOAL), "a vila grande pede carvão para as naves: " + w.demandOf(s));
        w.stockIn(s, LOG, 120, StockReason.ADMIN, 0);
        for (int day = 0; day < 3; day++) run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
        assertTrue(s.stockpile().count(CHARCOAL) >= 16, "queimou madeira em carvão vegetal: " + s.stockpile().asMap());
    }

    @Test
    void aCaravanBringsCoalToATownWithoutFuel() {
        var p = CaravanTest.pair(42);
        p.w().stockIn(p.town(), COBBLE, 200, StockReason.ADMIN, 0); // a pedra não falta: só o carvão
        p.w().stockIn(p.quarry(), COAL_ORE, 100, StockReason.ADMIN, 0);
        Caravan c = p.w().caravans().council(p.quarry(), 0).orElseThrow(() -> new AssertionError("nenhuma caravana"));
        assertTrue(c.cargo().getOrDefault(COAL_ORE, 0) > 0, "levou carvão para as naves da vila: " + c.cargo());
    }
}
