package dev.arcanum.visualbridge.visual;

/** The adapter supplies observed movement and entity eligibility without changing either. */
public record ProjectileVisualContext(boolean normalProjectile, float speed, boolean homing) {
    public ProjectileVisualContext {
        if (!Float.isFinite(speed) || speed <= 0) {
            speed = 0.75f;
        }
    }
}
