package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static dev.aetherfall.lwe.sim.ConstructionTest.*;
import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Numa vila pequena, o cozinheiro continua cozinheiro, mas metade do turno ajuda a erguer a vila. */
class SmallVillageTest {
    static Persona withJob(WorldSim w, Settlement s, Key job) {
        return s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.profession().filter(job::equals).isPresent()).findFirst().orElseThrow();
    }

    static Set<WorkKind> shifts(WorldSim w, Persona p) {
        Set<WorkKind> seen = EnumSet.noneOf(WorkKind.class);
        for (long h = 0; h < 8; h++) seen.add(w.workNow(p, h * 1000).orElseThrow());
        return seen;
    }

    @Test
    void theCookHelpsBuildingWhileTheVillageIsSmall() {
        WorldSim w = world(51, hut(2));
        Settlement s = village(w, FOREST_BEACH); // 10 moradores
        assertTrue(w.small(s));
        Persona cook = withJob(w, s, COOK);
        Set<WorkKind> seen = shifts(w, cook);
        assertTrue(seen.contains(WorkKind.COOK), "continua cozinhando: " + seen);
        assertTrue(seen.contains(WorkKind.GATHER), "metade do turno busca material: " + seen);
        assertEquals(cook.profession(), w.personas().get(cook.id()).orElseThrow().profession(), "o ofício não muda");
        // o guarda, o coletor e o construtor ficam no que fazem
        assertEquals(EnumSet.of(WorkKind.GATHER), shifts(w, withJob(w, s, GATHERER)));
    }

    @Test
    void aBiggerVillageKeepsItsSpecialists() {
        WorldSim w = world(52, hut(2));
        Settlement s = village(w, FOREST_BEACH);
        for (int i = 0; i < 4; i++) assertTrue(w.assignProfession(resident(w, s, "x" + i, GOBLIN), GATHERER));
        assertFalse(w.small(s), "14 moradores já não é vila pequena");
        assertEquals(EnumSet.of(WorkKind.COOK), shifts(w, withJob(w, s, COOK)));
    }
}
