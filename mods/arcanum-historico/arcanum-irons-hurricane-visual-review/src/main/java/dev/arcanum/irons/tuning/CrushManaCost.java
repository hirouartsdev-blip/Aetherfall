package dev.arcanum.irons.tuning;

import java.util.Objects;

/** Pure Crush cost formula; the native Iron's flow remains the only mana owner. */
public final class CrushManaCost {
    /** ceil(baseIronMana * (0.5 + 0.5 * size^2 * range)), saturated to int MAX_VALUE. */
    public static int calculate(int baseIronMana, CrushTuning tuning) {
        Objects.requireNonNull(tuning, "tuning");
        if (baseIronMana <= 0) {
            return 0;
        }
        long size = Math.round(tuning.size() * 10.0);
        long range = Math.round(tuning.range() * 10.0);
        // Three decimal factors and two halves share denominator 2,000.
        long numerator = (long) baseIronMana * (1_000L + size * size * range);
        long roundedUp = (numerator + 1_999L) / 2_000L;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, roundedUp));
    }

    private CrushManaCost() {
    }
}
