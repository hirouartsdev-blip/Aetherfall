package dev.arcanum.visualbridge.common.spell;

/** Small, deterministic rules for the delayed creature-impact form of Ars Crush. */
public final class CrushRules {
    public static final int MARK_TICKS = 12;
    public static final int FALL_TICKS = 8;
    public static final int RESULT_TICKS = 6;

    private CrushRules() {}

    public static double radius(double baseRadius, double radiusPerAoe, double maximumRadius, double aoe) {
        if (!Double.isFinite(baseRadius) || !Double.isFinite(radiusPerAoe)
                || !Double.isFinite(maximumRadius) || !Double.isFinite(aoe)) return 0;
        return Math.clamp(baseRadius + radiusPerAoe * Math.max(0, aoe), 0, maximumRadius);
    }

    /** The rune is a ground circle, so lateral movement is the escape condition. */
    public static boolean insideMark(double x, double z, double centerX, double centerZ, double radius) {
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(centerX)
                || !Double.isFinite(centerZ) || !Double.isFinite(radius) || radius < 0) return false;
        double dx = x - centerX, dz = z - centerZ;
        return dx * dx + dz * dz <= radius * radius;
    }
}
