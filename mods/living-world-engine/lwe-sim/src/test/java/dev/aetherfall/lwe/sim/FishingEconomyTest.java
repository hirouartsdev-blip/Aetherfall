package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.economy.GatherDef;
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

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Item 3.6: a vila perto da água escolhe um pescador e ele traz peixe longe dos jogadores. */
class FishingEconomyTest {
    static final Key FISHER = Key.lwe("fisher"), COD = mc("cod"), SALMON = mc("salmon");
    static final GatherDef FISH = new GatherDef(Key.lwe("fish"), COD, 1.5f, 64, false, true, List.of(), 0);

    static WorldSim world(long seed) {
        Definitions defs = Definitions.builder()
                .species(new SpeciesDef(VILLAGER, true, 600, Map.of(), List.of(GATHERER, FISHER, HAULER), Optional.empty(), 9))
                .faction(new FactionDef(MERCHANT_GUILD, "Guilda", Optional.empty(), List.of(VILLAGER), List.of(), FactionValues.DEFAULT))
                .profession(new ProfessionDef(GATHERER, WorkKind.GATHER, dev.aetherfall.lwe.sim.life.Schedule.DEFAULT, false))
                .profession(new ProfessionDef(HAULER, WorkKind.HAUL, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(FISHER, WorkKind.FISH, Schedule.DEFAULT, false))
                .build();
        WorldSim w = new WorldSim(defs, SimConfig.DEFAULT, WorldData.fresh(seed), new BudgetScheduler());
        w.setCatalog(CATALOG);
        w.setGatherables(List.of(FISH));
        return w;
    }

    static Settlement village(WorldSim w, int water) {
        Settlement s = settlement(w, "Beira-Rio", MERCHANT_GUILD, 0, 0);
        s.setSurvey(new Survey(0, Map.of(Key.lwe("fish"), water), Map.of(), 25));
        for (int i = 0; i < 4; i++) w.assignProfession(resident(w, s, "c" + i, VILLAGER), GATHERER);
        for (int i = 0; i < 4; i++) w.assignProfession(resident(w, s, "h" + i, VILLAGER), HAULER);
        return s;
    }

    static long fishers(WorldSim w, Settlement s) {
        return s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.profession().filter(FISHER::equals).isPresent()).count();
    }

    @Test
    void aRiversideVillagePicksAFisherWhoBringsFish() {
        WorldSim w = world(1);
        Settlement s = village(w, 200);
        w.rebalanceJobs(s);
        assertTrue(fishers(w, s) >= 1, "virou pescador alguém da vila à beira do rio");
        for (long t = 1000; t <= 2 * SimTime.TICKS_PER_DAY; t += 1000) w.economyHour(s, t);
        int fish = s.stockpile().count(COD) + s.stockpile().count(SALMON);
        assertTrue(fish >= 6, "o pescador trouxe peixe: " + fish);
    }

    @Test
    void noWaterNoFisher() {
        WorldSim w = world(2);
        Settlement s = village(w, 0);
        w.rebalanceJobs(s);
        assertEquals(0, fishers(w, s));
    }
}
