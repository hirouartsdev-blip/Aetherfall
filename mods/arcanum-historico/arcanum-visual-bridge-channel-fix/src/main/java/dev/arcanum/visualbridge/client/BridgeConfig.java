package dev.arcanum.visualbridge.client;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class BridgeConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue SIZE_MULTIPLIER;
    public static final ModConfigSpec.IntValue TRAIL_BUDGET;
    public static final ModConfigSpec.IntValue IMPACT_BUDGET;
    public static final ModConfigSpec.IntValue MAX_DISTANCE;
    public static final ModConfigSpec.BooleanValue SHOULDER_ORIGIN;
    public static final ModConfigSpec.BooleanValue CAST_GESTURE;
    public static final ModConfigSpec.IntValue HURRICANE_PARTICLE_BUDGET;
    public static final ModConfigSpec.DoubleValue HURRICANE_DENSITY;
    static {
        var builder = new ModConfigSpec.Builder();
        ENABLED = builder.comment("Enable visual replacement for supported elemental Ars projectiles, including hybrids.").define("enabled", true);
        SIZE_MULTIPLIER = builder.comment("Visual size only. Never changes the hitbox or damage.")
                .defineInRange("sizeMultiplier", 1.0, 0.5, 2.0);
        TRAIL_BUDGET = builder.comment("Maximum bridge flight particles per client tick across all projectiles.")
                .defineInRange("trailParticlesPerTick", 96, 0, 512);
        IMPACT_BUDGET = builder.comment("Maximum bridge impact particles per client tick across all impacts.")
                .defineInRange("impactParticlesPerTick", 160, 0, 512);
        MAX_DISTANCE = builder.comment("Distance at which bridge particles are emitted. Models retain normal culling.")
                .defineInRange("particleDistance", 64, 8, 128);
        SHOULDER_ORIGIN = builder.comment("Draw supported projectiles below the eyes, from the casting shoulder, converging to the original aim.")
                .define("shoulderOrigin", true);
        CAST_GESTURE = builder.comment("Brief arm extension for supported elemental projectiles. Does not delay the actual cast or add cooldown.")
                .define("castGesture", true);
        builder.push("hurricane");
        HURRICANE_PARTICLE_BUDGET = builder.comment("Maximum new vortex particles per tick across all visible hurricanes.")
                .defineInRange("particlesPerTick", 36, 0, 128);
        HURRICANE_DENSITY = builder.comment("Cloud density only. Changes no radius, forces, mana or hitboxes.")
                .defineInRange("density", 1.0, 0.25, 2.0);
        builder.pop();
        SPEC = builder.build();
    }
    private BridgeConfig() {}
}
