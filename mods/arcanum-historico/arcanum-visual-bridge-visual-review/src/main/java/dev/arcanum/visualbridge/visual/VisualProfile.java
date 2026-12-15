package dev.arcanum.visualbridge.visual;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Presentation parameters only. durationTicks describes the Ignite effect estimate,
 * never projectile expiration, damage, mana, collision dimensions, or movement.
 */
public record VisualProfile(float intensity, int projectileCount, int durationTicks, float radius,
                            float speed, int pierce, boolean homing, int aoe, String visualKey) {
    public static final String FIRE_PROJECTILE = "arcanum_visual_bridge:projectile_fire";
    private static final Pattern KEY_PATTERN = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");

    /** Keeps the initial fire adapter's eight-parameter API while other rules can choose a style. */
    public VisualProfile(float intensity, int projectileCount, int durationTicks, float radius,
                         float speed, int pierce, boolean homing, int aoe) {
        this(intensity, projectileCount, durationTicks, radius, speed, pierce, homing, aoe, FIRE_PROJECTILE);
    }

    public VisualProfile {
        Objects.requireNonNull(visualKey, "visualKey");
        if (!KEY_PATTERN.matcher(visualKey).matches()) {
            throw new IllegalArgumentException("Visual keys must be namespaced: " + visualKey);
        }
        if (!Float.isFinite(intensity) || intensity <= 0 || projectileCount < 1
                || durationTicks < 0 || !Float.isFinite(radius) || radius <= 0
                || !Float.isFinite(speed) || speed <= 0 || pierce < 0 || aoe < 0) {
            throw new IllegalArgumentException("Invalid visual profile");
        }
    }
}
