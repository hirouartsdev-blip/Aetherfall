package dev.arcanum.visualbridge.common.spell;

/** Bounded interaction rules for a fire projectile crossing an existing wind field. */
public final class HurricaneFireRules {
    private HurricaneFireRules() {}

    public static boolean mayAbsorb(boolean alreadyFire, boolean hasFireGlyph, int projectileId, int launchProjectileId) {
        return !alreadyFire && hasFireGlyph && projectileId != launchProjectileId;
    }

    public static boolean pulseReady(long now, long lastPulse, int intervalTicks) {
        return intervalTicks > 0 && now >= lastPulse && now - lastPulse >= intervalTicks;
    }

    /** A never-attempted timestamp must not participate in subtraction (it is Long.MIN_VALUE). */
    public static boolean fireTrailReady(long now, long lastAttempt, int intervalTicks) {
        return intervalTicks > 0 && (lastAttempt == Long.MIN_VALUE || pulseReady(now, lastAttempt, intervalTicks));
    }

    public static boolean insideColumn(double x, double y, double z, double centerX, double baseY,
                                       double centerZ, double radius, double height) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(centerX) || !Double.isFinite(baseY) || !Double.isFinite(centerZ)
                || !Double.isFinite(radius) || !Double.isFinite(height) || radius <= 0 || height <= 0) return false;
        double relativeY = y - baseY;
        if (relativeY < -0.15 || relativeY > height) return false;
        double vertical = Math.clamp(relativeY / height, 0, 1);
        double localRadius = radius * (0.45 + 0.55 * vertical);
        double dx = x - centerX, dz = z - centerZ;
        return dx * dx + dz * dz < localRadius * localRadius;
    }

    /** Samples the swept path so a fast projectile does not need a direct entity collision. */
    public static boolean segmentCrossesColumn(double fromX, double fromY, double fromZ,
                                               double toX, double toY, double toZ,
                                               double centerX, double baseY, double centerZ,
                                               double radius, double height) {
        if (!Double.isFinite(fromX) || !Double.isFinite(fromY) || !Double.isFinite(fromZ)
                || !Double.isFinite(toX) || !Double.isFinite(toY) || !Double.isFinite(toZ)) return false;
        for (int step = 0; step <= 16; step++) {
            double t = step / 16.0;
            if (insideColumn(fromX + (toX - fromX) * t, fromY + (toY - fromY) * t,
                    fromZ + (toZ - fromZ) * t, centerX, baseY, centerZ, radius, height)) return true;
        }
        return false;
    }
}
