package dev.arcanum.irons.spells.crush;

/** Deterministic sizing, reaction and fall rules retained from the earlier Arcanum action. */
public final class CrushRules {
    public static final int MARK_TICKS = 12;
    public static final int FALL_TICKS = 8;
    public static final int RESULT_TICKS = 6;

    public static double radius(double baseRadius, double radiusPerAoe, double maximumRadius, double aoe) {
        if (!Double.isFinite(baseRadius) || !Double.isFinite(radiusPerAoe)
                || !Double.isFinite(maximumRadius) || !Double.isFinite(aoe)) return 0;
        return Math.clamp(baseRadius + radiusPerAoe * Math.max(0, aoe), 0, maximumRadius);
    }

    /** Lateral escape uses the marked circle, never a position following the target. */
    public static boolean insideMark(double x, double z, double centerX, double centerZ, double radius) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(centerX)
                || !Double.isFinite(centerZ) || !Double.isFinite(radius) || radius < 0) return false;
        double dx = x - centerX, dz = z - centerZ;
        return dx * dx + dz * dz <= radius * radius;
    }

    public static float fallProgress(double age, int durationTicks) {
        if (!Double.isFinite(age)) return 0;
        return (float) Math.clamp(age / Math.max(1, durationTicks), 0, 1);
    }

    private CrushRules() { }
}
