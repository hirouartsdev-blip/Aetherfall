package dev.arcanum.irons.hurricane.field;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server controls for both native Iron spells. No Ars, progression or parallel mana. */
public final class HurricaneFieldConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue BASE_RADIUS, BASE_HEIGHT, BASE_DISTANCE, TRAVEL_SPEED;
    public static final ModConfigSpec.DoubleValue ATTRACTION, ROTATION, LIFT, NATIVE_CAPACITY, MAX_ACCELERATION;
    public static final ModConfigSpec.DoubleValue TOP_RELEASE_HEIGHT;
    public static final ModConfigSpec.IntValue BASE_DURATION, GROWTH_TICKS, TOP_DWELL;
    public static final ModConfigSpec.IntValue MAX_ACTIVE, MAX_PER_CASTER, MAX_ENTITIES, MAX_CAPTURED;
    public static final ModConfigSpec.IntValue FIRE_PULSE_INTERVAL, FIRE_DURATION;
    static {
        var b = new ModConfigSpec.Builder();
        b.push("hurricane");
        BASE_RADIUS = b.defineInRange("baseRadius", 3.0, 1.0, 12.0);
        BASE_HEIGHT = b.defineInRange("baseHeight", 10.0, 3.0, 24.0);
        BASE_DISTANCE = b.comment("Maximum advance before range tuning. Legacy radius-three launch travelled 21.6 blocks.")
                .defineInRange("baseDistance", 21.6, 1.0, 40.0);
        TRAVEL_SPEED = b.defineInRange("travelSpeed", 0.35, 0.1, 1.2);
        BASE_DURATION = b.comment("Minimum lifetime; automatically extended to cover the complete slow journey plus twenty ticks.")
                .defineInRange("baseDurationTicks", 200, 20, 1200);
        GROWTH_TICKS = b.defineInRange("growthTicks", 20, 1, 100);
        ATTRACTION = b.defineInRange("attraction", 1.5, 0.1, 4.0);
        ROTATION = b.defineInRange("rotation", 1.0, 0.1, 3.0);
        LIFT = b.defineInRange("lift", 1.0, 0.1, 3.0);
        NATIVE_CAPACITY = b.comment("Effective weight capacity; entity volume and knockback resistance reduce response.")
                .defineInRange("nativeWeightCapacity", 3.0, 0.1, 100.0);
        MAX_ACCELERATION = b.comment("Maximum additional native acceleration per tick; existing velocity is retained.")
                .defineInRange("maximumNativeAcceleration", 0.28, 0.02, 0.8);
        TOP_RELEASE_HEIGHT = b.defineInRange("topReleaseHeight", 0.86, 0.7, 0.98);
        TOP_DWELL = b.defineInRange("topDwellTicks", 16, 0, 100);
        MAX_ACTIVE = b.defineInRange("maximumActive", 32, 1, 64);
        MAX_PER_CASTER = b.defineInRange("maximumPerCaster", 2, 1, 8);
        MAX_ENTITIES = b.defineInRange("maximumEntitiesPerField", 128, 8, 256);
        MAX_CAPTURED = b.comment("Maximum simultaneous sustained captures, shared by creatures, loose objects and supported physics bodies.")
                .defineInRange("maximumCapturedPerField", 8, 1, 128);
        FIRE_PULSE_INTERVAL = b.comment("Refreshes vanilla burning only; this does not apply another hurt pulse.")
                .defineInRange("firePulseTicks", 20, 5, 200);
        FIRE_DURATION = b.comment("Native port proposal: forty ticks of vanilla burning, refreshed while inside the fire funnel.")
                .defineInRange("fireDurationTicks", 40, 1, 200);
        HurricaneSableConfig.define(b);
        b.pop();
        SPEC = b.build();
    }
    private HurricaneFieldConfig() { }
}
