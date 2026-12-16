package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.combat.RaidRules;
import dev.aetherfall.lwe.sim.combat.RaidRules.Mode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RaidRulesTest {
    @Test
    void weakVillagesSealStrongOnesClear() {
        double recruits = 3 * RaidRules.soldier(0, 1);   // 3 recrutas de malha: 4,5
        double veterans = 4 * RaidRules.soldier(2, 2);   // 4 veteranos de ferro: 12
        assertEquals(Mode.SEAL, RaidRules.decide(recruits, 2));
        assertEquals(Mode.CLEAR, RaidRules.decide(veterans, 2));
        assertEquals(Mode.CLEAR, RaidRules.decide(recruits, 0), "sem spawner é só entrar");
    }

    @Test
    void farFromPlayersTheOutcomeFollowsStrength() {
        assertEquals(0.7, RaidRules.clearChance(6, 2), 1e-9);
        assertEquals(0.95, RaidRules.clearChance(30, 2), 1e-9);
        assertTrue(RaidRules.clearChance(2, 2) < 0.6);
        assertTrue(RaidRules.losses(4, 2, 4, 0.5) >= RaidRules.losses(12, 2, 4, 0.5), "força pouca, mais mortos");
        assertEquals(0, RaidRules.losses(30, 1, 4, 0.0));
    }

    @Test
    void theGroupComesBackWhenThingsGetUgly() {
        assertFalse(RaidRules.retreat(0.8f, 4, 4));
        assertTrue(RaidRules.retreat(0.35f, 4, 4), "muito ferido");
        assertTrue(RaidRules.retreat(0.9f, 2, 4), "perdeu metade");
        assertFalse(RaidRules.retreat(0.9f, 3, 4));
    }
}
