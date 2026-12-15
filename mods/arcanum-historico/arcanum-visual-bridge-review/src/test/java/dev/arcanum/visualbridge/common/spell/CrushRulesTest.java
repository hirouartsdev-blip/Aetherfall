package dev.arcanum.visualbridge.common.spell;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CrushRulesTest {
    @Test void exposesAReactionWindowBeforeTheFallingImpact() {
        assertEquals(12, CrushRules.MARK_TICKS);
        assertEquals(8, CrushRules.FALL_TICKS);
        assertEquals(20, CrushRules.MARK_TICKS + CrushRules.FALL_TICKS);
    }

    @Test void aoeWidensTheMarkedEscapeCircleButRespectsServerMaximum() {
        assertEquals(0.85, CrushRules.radius(0.85, 1, 5, 0), 1.0e-9);
        assertEquals(2.85, CrushRules.radius(0.85, 1, 5, 2), 1.0e-9);
        assertEquals(5, CrushRules.radius(0.85, 1, 5, 20), 1.0e-9);
        assertEquals(0.85, CrushRules.radius(0.85, 1, 5, -2), 1.0e-9);
    }

    @Test void targetCanEscapeByLeavingTheGroundCircle() {
        assertTrue(CrushRules.insideMark(0.5, 0, 0, 0, 0.85));
        assertFalse(CrushRules.insideMark(0.86, 0, 0, 0, 0.85));
        assertFalse(CrushRules.insideMark(Double.NaN, 0, 0, 0, 0.85));
    }
}
