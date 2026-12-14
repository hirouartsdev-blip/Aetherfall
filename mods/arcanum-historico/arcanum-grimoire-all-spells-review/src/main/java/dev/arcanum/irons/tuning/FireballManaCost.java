package dev.arcanum.irons.tuning;

import java.util.Objects;

/** Pure cost calculation; it never reads or changes a player's mana. */
public final class FireballManaCost {
    /** ceil(baseIronMana * (0.5 + 0.5 * size^2 * speed * range)), saturated to a positive int. */
    public static int calculate(int baseIronMana, FireballTuning tuning) {
        Objects.requireNonNull(tuning, "tuning");
        if (baseIronMana <= 0) {
            return 0;
        }
        long size = Math.round(tuning.size() * 10.0);
        long speed = Math.round(tuning.speed() * 10.0);
        long range = Math.round(tuning.range() * 10.0);
        // Four factors in tenths; the fixed half and tuned half share denominator 20,000.
        // Even int MAX_VALUE and the largest tuning fit in long.
        long tunedNumerator = size * size * speed * range;
        long numerator = (long) baseIronMana * (10_000L + tunedNumerator);
        long roundedUp = (numerator + 19_999L) / 20_000L;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, roundedUp));
    }

    private FireballManaCost() {
    }
}
