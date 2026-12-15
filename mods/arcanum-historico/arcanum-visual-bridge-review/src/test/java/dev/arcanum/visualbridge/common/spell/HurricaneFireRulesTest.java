package dev.arcanum.visualbridge.common.spell;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HurricaneFireRulesTest {
    @Test void onlyARecognizedFireSpellCanChargeOneWindField() {
        assertTrue(HurricaneFireRules.mayAbsorb(false, true, 12, -1));
        assertFalse(HurricaneFireRules.mayAbsorb(true, true, 12, -1));
        assertFalse(HurricaneFireRules.mayAbsorb(false, false, 12, -1));
        assertFalse(HurricaneFireRules.mayAbsorb(false, true, 12, 12));
    }

    @Test void fireDamagePulsesUseAStableTickInterval() {
        assertTrue(HurricaneFireRules.pulseReady(100, 0, 20));
        assertFalse(HurricaneFireRules.pulseReady(119, 100, 20));
        assertTrue(HurricaneFireRules.pulseReady(120, 100, 20));
        assertFalse(HurricaneFireRules.pulseReady(120, 100, 0));
        assertFalse(HurricaneFireRules.pulseReady(99, 100, 20));
    }

    @Test void fireTrailAllowsItsFirstAttemptThenHonorsTheConfiguredInterval() {
        assertTrue(HurricaneFireRules.fireTrailReady(100, Long.MIN_VALUE, 20));
        assertTrue(HurricaneFireRules.fireTrailReady(100, 80, 20));
        assertFalse(HurricaneFireRules.fireTrailReady(99, 100, 20));
        assertFalse(HurricaneFireRules.fireTrailReady(119, 100, 20));
        assertTrue(HurricaneFireRules.fireTrailReady(120, 100, 20));
        assertFalse(HurricaneFireRules.fireTrailReady(120, Long.MIN_VALUE, 0));
    }

    @Test void sweptProjectilesCanEnterTheHurricaneWithoutTouchingTheCaster() {
        assertTrue(HurricaneFireRules.segmentCrossesColumn(-3, 4, 0, 3, 4, 0,
                0, 0, 0, 2, 8));
        assertFalse(HurricaneFireRules.segmentCrossesColumn(-3, 10, 0, 3, 10, 0,
                0, 0, 0, 2, 8));
        assertFalse(HurricaneFireRules.segmentCrossesColumn(-3, 4, 4, 3, 4, 4,
                0, 0, 0, 2, 8));
    }
}
