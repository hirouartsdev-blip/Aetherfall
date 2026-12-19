package dev.arcanum.irons.tuning;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FireballManaCostTest {
    @Test
    void preservesDefaultAndZeroCostsAndUsesMathematicalCeiling() {
        assertEquals(60, FireballManaCost.calculate(60, FireballTuning.DEFAULT));
        assertEquals(0, FireballManaCost.calculate(0, new FireballTuning(2, 2, 3)));
        assertEquals(0, FireballManaCost.calculate(-1, FireballTuning.DEFAULT));
        assertEquals(32, FireballManaCost.calculate(60, new FireballTuning(0.5, 0.5, 0.5)));
        assertEquals(1, FireballManaCost.calculate(1, new FireballTuning(0.5, 0.5, 0.5)));
        assertEquals(61, FireballManaCost.calculate(50, new FireballTuning(1.2, 1, 1)));
        assertEquals(750, FireballManaCost.calculate(60, new FireballTuning(2, 2, 3)));
    }

    @Test
    void eachParameterIsMonotonicAndHugeBaseSaturatesWithoutOverflow() {
        int baseline = FireballManaCost.calculate(60, FireballTuning.DEFAULT);
        assertTrue(FireballManaCost.calculate(60, new FireballTuning(1.1, 1, 1)) > baseline);
        assertTrue(FireballManaCost.calculate(60, new FireballTuning(1, 1.1, 1)) > baseline);
        assertTrue(FireballManaCost.calculate(60, new FireballTuning(1, 1, 1.1)) > baseline);
        assertEquals(Integer.MAX_VALUE, FireballManaCost.calculate(Integer.MAX_VALUE, new FireballTuning(2, 2, 3)));
        assertEquals(Integer.MAX_VALUE, FireballManaCost.calculate(Integer.MAX_VALUE, FireballTuning.DEFAULT));
    }
}
