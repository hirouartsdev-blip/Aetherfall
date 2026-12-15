package dev.arcanum.visualbridge.progression;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class ManaRulesTest {
    @Test void defaultMultiplierPreservesExistingDiscountsAndRounding() {
        for (int cost : new int[] {-1, 0, 1, 3, 40, 105, Integer.MAX_VALUE}) {
            for (double efficiency : new double[] {0, 0.05, 0.5, 0.9, Double.NaN}) {
                assertEquals(ManaRules.discountedCost(cost, efficiency, 0.1, 0.05, 0.5),
                        ManaRules.configuredCost(cost, efficiency, 0.1, 0.05, 0.5, 1.0));
            }
        }
    }
    @Test void configuredCastingCostScalesAfterTheExistingDiscount() {
        assertEquals(63, ManaRules.configuredCost(105, 0.1, 0.05, 0.05, 0.5, 0.75));
        assertEquals(168, ManaRules.configuredCost(105, 0.1, 0.05, 0.05, 0.5, 2.0));
        // Discount rounds first: ceil(3 * .95) = 3; ceil(3 * .5) = 2.
        assertEquals(2, ManaRules.configuredCost(3, 0.05, 0, 0, 0.5, 0.5));
    }
    @Test void configuredCastingCostKeepsFreeRecipesAndSaturatesSafely() {
        assertEquals(0, ManaRules.configuredCost(0, 0, 0, 0, 0.5, 10));
        assertEquals(0, ManaRules.configuredCost(-5, 0, 0, 0, 0.5, 10));
        assertEquals(1, ManaRules.configuredCost(1, 0.5, 0.5, 0.05, 0.5, 0.1));
        assertEquals(Integer.MAX_VALUE, ManaRules.configuredCost(Integer.MAX_VALUE, 0, 0, 0, 0.5, 10));
    }
    @Test void invalidMultipliersFallBackOrClampWithoutChangingTheReserve() {
        assertEquals(100, ManaRules.configuredCost(100, 0, 0, 0, 0.5, Double.NaN));
        assertEquals(100, ManaRules.configuredCost(100, 0, 0, 0, 0.5, Double.POSITIVE_INFINITY));
        assertEquals(10, ManaRules.configuredCost(100, 0, 0, 0, 0.5, -1));
        assertEquals(1000, ManaRules.configuredCost(100, 0, 0, 0, 0.5, 100));
    }

    @Test void continuousOriginsKeepLargeReservesRareAndIndependentFromColorAndSchool() {
        Random random = new Random(8192);
        int low = Integer.MAX_VALUE, high = 0;
        var counts = new java.util.EnumMap<ManaTier, Integer>(ManaTier.class);
        java.util.Set<Integer> colors = new java.util.HashSet<>();
        java.util.Set<Object> schools = new java.util.HashSet<>();
        for (int i = 0; i < 1_000_000; i++) {
            var origin = ManaOrigin.roll(random, 100, 0.01, 0.099, 0.00099, 0.00001, 0.05);
            low = Math.min(low, origin.birthMana()); high = Math.max(high, origin.birthMana());
            counts.merge(origin.tier(), 1, Integer::sum);
            colors.add(origin.color()); schools.add(origin.affinity());
            assertEquals(origin.tier() != ManaTier.NO_MANA, origin.hasMana());
        }
        assertEquals(0, low); assertTrue(high > 100_000);
        assertTrue(counts.get(ManaTier.NORMAL) > 880_000);
        assertTrue(counts.get(ManaTier.HIGH) < 1500);
        assertTrue(counts.get(ManaTier.GOD) > 0 && counts.get(ManaTier.GOD) < 30);
        assertTrue(counts.get(ManaTier.NO_MANA) > 9000 && counts.get(ManaTier.NO_MANA) < 11000);
        assertEquals(ManaOrigin.PALETTE.length, colors.size()); assertEquals(dev.arcanum.visualbridge.visual.GlyphSemantics.Element.values().length, schools.size());
    }
    @Test void reductionsAreBoundedAndKeepZeroCostUnchanged() {
        assertEquals(50, ManaRules.discountedCost(100, 0.9, 0.8, 0.05, 0.5));
        assertEquals(1, ManaRules.discountedCost(1, 0.5, 0.5, 0.05, 0.5));
        assertEquals(0, ManaRules.discountedCost(0, 0.5, 0.5, 0.05, 0.5));
        assertEquals(95, ManaRules.discountedCost(100, Double.NaN, 0, 0.05, 0.5));
    }
    @Test void revelationUsesMaximumManaWithDiminishingReturnsAndBoundedSize() {
        assertTrue(ManaRules.revealScale(500, 8) > ManaRules.revealScale(100, 8));
        assertEquals(8, ManaRules.revealScale(1e10, 8));
        assertEquals(1, ManaRules.revealScale(Double.NaN, 8));
    }
    @Test void hidingDoesNotChangeBirthIdentity() {
        var origin = ManaOrigin.roll(new Random(2), 100, 0, 0.099, 0.00099, 0.00001, 0.05);
        assertEquals(origin.birthMana(), origin.visible(false).birthMana());
        assertEquals(origin.color(), origin.visible(false).color());
        assertEquals(origin.affinity(), origin.visible(false).affinity());
        assertEquals(origin.tier(), origin.visible(false).tier());
    }
    @Test void manaLessIdentityCannotBeTurnedIntoAnOrdinaryReserveOrShown() {
        var origin = ManaOrigin.roll(new Random(2), 100, 1, 0.099, 0.00099, 0.00001, 0.05);
        assertEquals(0, origin.birthMana()); assertFalse(origin.hasMana());
        assertFalse(origin.visible(true).spiritVisible());
        assertThrows(IllegalArgumentException.class, () -> new ManaOrigin(100, origin.color(), origin.affinity(), false, ManaTier.NO_MANA));
        assertThrows(IllegalArgumentException.class, () -> new ManaOrigin(0, origin.color(), origin.affinity(), false, ManaTier.GOD));
    }
}

