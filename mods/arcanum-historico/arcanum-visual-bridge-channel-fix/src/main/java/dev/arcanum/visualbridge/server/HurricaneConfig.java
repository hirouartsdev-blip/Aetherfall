package dev.arcanum.visualbridge.server;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Real server controls shared by native entities and optional rigid-body adapters. */
public final class HurricaneConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue BASE_RADIUS, AREA_STEP, BASE_HEIGHT, HEIGHT_STEP;
    public static final ModConfigSpec.DoubleValue ATTRACTION, ROTATION, LIFT, NATIVE_CAPACITY, MAX_ACCELERATION, SABLE_FORCE, SABLE_AIR_SPEED, SABLE_AIR_DRAG;
    public static final ModConfigSpec.IntValue BASE_DURATION, DURATION_STEP, MAX_ACTIVE, MAX_PER_CASTER, MAX_ENTITIES, TOP_DWELL;
    public static final ModConfigSpec.DoubleValue TOP_RELEASE_HEIGHT;
    public static final ModConfigSpec.IntValue FIRE_PULSE_INTERVAL, FIRE_TRAIL_INTERVAL, MAX_FIRE_TRAIL_BLOCKS;
    public static final ModConfigSpec.DoubleValue TRAVEL_SPEED;
    static {
        var b = new ModConfigSpec.Builder();
        b.push("hurricane");
        BASE_RADIUS = b.defineInRange("baseRadius", 3.0, 1.0, 12.0);
        AREA_STEP = b.defineInRange("radiusPerAreaAugment", 2.0, 0.25, 4.0);
        BASE_HEIGHT = b.defineInRange("baseHeight", 10.0, 3.0, 24.0);
        HEIGHT_STEP = b.defineInRange("heightPerAreaAugment", 3.0, 0.0, 6.0);
        TRAVEL_SPEED = b.comment("Travelling field speed in blocks per tick. Captured targets receive this wind drift, not assigned velocity.")
                .defineInRange("travelSpeed", 0.35, 0.1, 1.2);
        BASE_DURATION = b.defineInRange("baseDurationTicks", 200, 20, 1200);
        DURATION_STEP = b.defineInRange("durationPerExtendAugment", 100, 20, 400);
        ATTRACTION = b.comment("Radial containment. No teleporting, movement lock or forced dismount.")
                .defineInRange("attraction", 1.5, 0.1, 4.0);
        ROTATION = b.defineInRange("rotation", 1.0, 0.1, 3.0);
        LIFT = b.defineInRange("lift", 1.0, 0.1, 3.0);
        TOP_RELEASE_HEIGHT = b.comment("Fraction of height where containment weakens and targets are thrown out while the field continues.")
                .defineInRange("topReleaseHeight", 0.86, 0.7, 0.98);
        TOP_DWELL = b.comment("Time circulating near the top before ejection; never pauses target movement.")
                .defineInRange("topDwellTicks", 16, 0, 100);
        NATIVE_CAPACITY = b.comment("Native effective weight capacity per power unit. Human-sized entity weight is approximately one; Sable uses real mass instead.")
                .defineInRange("nativeWeightCapacity", 3.0, 0.1, 100.0);
        MAX_ACCELERATION = b.comment("Maximum added native entity acceleration per tick; does not overwrite existing velocity.")
                .defineInRange("maximumNativeAcceleration", 0.28, 0.02, 0.8);
        SABLE_FORCE = b.comment("Maximum field scale in Sable force units; actual mass/inertia remain in the physics backend.")
                .defineInRange("sableForce", 500.0, 50.0, 100000.0);
        SABLE_AIR_SPEED = b.comment("Target circulation speed; air applies forces and never assigns body velocity.")
                .defineInRange("sableAirSpeed", 4.0, 0.5, 20.0);
        SABLE_AIR_DRAG = b.comment("Velocity relaxation per second, bounded by available force and actual body mass.")
                .defineInRange("sableAirDrag", 2.0, 0.1, 8.0);
        MAX_ACTIVE = b.defineInRange("maximumActive", 32, 1, 64);
        MAX_PER_CASTER = b.defineInRange("maximumPerCaster", 2, 1, 8);
        MAX_ENTITIES = b.defineInRange("maximumEntitiesPerField", 128, 8, 256);
        FIRE_PULSE_INTERVAL = b.comment("Ticks between vanilla fire-duration refreshes for a creature inside a fire hurricane.")
                .defineInRange("fireDamagePulseTicks", 20, 5, 200);
        FIRE_TRAIL_INTERVAL = b.comment("Ticks between bounded attempts to light a wooden floor along a fire hurricane path.")
                .defineInRange("fireTrailAttemptTicks", 5, 1, 40);
        MAX_FIRE_TRAIL_BLOCKS = b.comment("Maximum number of normal fire blocks this field may place; mob griefing and Ars claim checks still apply.")
                .defineInRange("maximumFireTrailBlocks", 12, 0, 64);
        b.pop(); SPEC = b.build();
    }
    private HurricaneConfig() {}
}
