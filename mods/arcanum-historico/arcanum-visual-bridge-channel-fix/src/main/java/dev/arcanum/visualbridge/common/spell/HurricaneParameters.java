package dev.arcanum.visualbridge.common.spell;

import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import dev.arcanum.visualbridge.server.HurricaneConfig;

/** Parameters derived from the actual Ars effect stats; reusable by the future conditional editor. */
public record HurricaneParameters(double power, double radius, double height, int duration) {
    public HurricaneParameters {
        if (!Double.isFinite(power) || !Double.isFinite(radius) || !Double.isFinite(height)
                || power < 0.25 || power > 4 || radius < 1 || radius > 24 || height < 3 || height > 48
                || duration < 20 || duration > 2400) throw new IllegalArgumentException("Invalid hurricane parameters");
    }
    public static HurricaneParameters from(SpellStats stats) {
        return new HurricaneParameters(bound(1 + 0.5 * stats.getAmpMultiplier(), 0.25, 4, 1),
                bound(HurricaneConfig.BASE_RADIUS.get() + HurricaneConfig.AREA_STEP.get() * stats.getAoeMultiplier(), 1, 24, 3),
                bound(HurricaneConfig.BASE_HEIGHT.get() + HurricaneConfig.HEIGHT_STEP.get() * stats.getAoeMultiplier()
                        + Math.max(0, stats.getAmpMultiplier()) * 1.5, 3, 48, 10),
                (int) bound(HurricaneConfig.BASE_DURATION.get() + HurricaneConfig.DURATION_STEP.get() * stats.getDurationMultiplier(), 20, 2400, 200));
    }
    public boolean allowedAt(int level) {
        int bracket = (Math.clamp(level, 1, 20) - 1) / 4;
        return radius <= new double[]{6, 9, 12, 18, 24}[bracket]
                && height <= new double[]{16, 22, 28, 38, 48}[bracket]
                && power <= 2 + bracket * 0.5 && duration <= new int[]{300, 500, 800, 1200, 2400}[bracket];
    }
    public HurricaneParameters forCaster(net.minecraft.world.entity.LivingEntity caster) {
        return new HurricaneParameters(Math.clamp(power * dev.arcanum.visualbridge.progression.BridgeAttributes.value(caster,
                dev.arcanum.visualbridge.progression.BridgeAttributes.WIND_POWER, 1), 0.25, 4), radius, height,
                (int) Math.clamp(Math.round(duration * dev.arcanum.visualbridge.progression.BridgeAttributes.value(caster,
                        dev.arcanum.visualbridge.progression.BridgeAttributes.WIND_DURATION, 1)), 20, 2400));
    }
    public int requiredMastery() {
        for (int level = 1; level <= 20; level++) if (allowedAt(level)) return level;
        return 20;
    }
    private static double bound(double value, double min, double max, double fallback) {
        return Double.isFinite(value) ? Math.clamp(value, min, max) : fallback;
    }
}
