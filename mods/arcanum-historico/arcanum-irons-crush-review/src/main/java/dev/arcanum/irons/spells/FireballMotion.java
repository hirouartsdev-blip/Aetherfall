package dev.arcanum.irons.spells;

/** Distance budget for the pilot projectile. Parameter bounds belong to the tuning backend. */
public final class FireballMotion {
    public static final double BASE_SIZE = 1.0;
    public static final double BASE_SPEED = 1.15;
    public static final double BASE_RANGE = 345.0;

    public static double speed(double multiplier) {
        return positive("speed", BASE_SPEED * positive("speed multiplier", multiplier));
    }

    public static double range(double multiplier) {
        return positive("range", BASE_RANGE * positive("range multiplier", multiplier));
    }

    /** Clips the last collision sweep as well as the subsequent movement. */
    public static double segmentDistance(double requestedDistance, double remainingDistance) {
        if (!Double.isFinite(requestedDistance) || !Double.isFinite(remainingDistance)
                || requestedDistance < 0 || remainingDistance < 0) {
            throw new IllegalArgumentException("Projectile distances must be finite and nonnegative");
        }
        return Math.min(requestedDistance, remainingDistance);
    }

    public static int lifetimeTicks(double speedMultiplier, double rangeMultiplier) {
        double ticks = Math.ceil(range(rangeMultiplier) / speed(speedMultiplier)) + 2;
        if (!Double.isFinite(ticks) || ticks > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Projectile lifetime exceeds the tick counter");
        }
        return (int) ticks;
    }

    public static double positive(String name, double value) {
        if (!Double.isFinite(value) || value <= 0) {
            throw new IllegalArgumentException(name + " must be finite and positive");
        }
        return value;
    }

    private FireballMotion() { }
}
