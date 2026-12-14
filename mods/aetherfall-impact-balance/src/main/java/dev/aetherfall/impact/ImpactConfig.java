package dev.aetherfall.impact;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-owned impact and recovery settings; no character data is changed. */
public final class ImpactConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ENABLED, AFFECT_CREATIVE;
    private static final ModConfigSpec.DoubleValue CAPACITY, DAMAGE_MULTIPLIER, IMMEDIATE_DAMAGE,
            DECAY_PER_SECOND, INSTANT_FALL_DISTANCE, RELEASE_SPEED, MAX_LAUNCH_SPEED;
    private static final ModConfigSpec.IntValue DECAY_DELAY, RECOVERY_GRACE,
            RECOVERY_MIN_TICKS, RECOVERY_MAX_TICKS;

    static {
        var builder = new ModConfigSpec.Builder();
        ENABLED = builder.comment("Enable accumulated physical impact reactions for players.",
                "Manual ragdolls and mob ragdolls are preserved.")
                .define("enabled", true);
        AFFECT_CREATIVE = builder.comment("Allow automatic impact reactions for creative players.")
                .define("affectCreative", false);
        builder.push("impact");
        CAPACITY = builder.comment("Impact points needed to ragdoll. Only confirmed physical damage adds points.")
                .defineInRange("capacity", 16.0, 0.1, 10000.0);
        DAMAGE_MULTIPLIER = builder.comment("Impact points per point of actual physical damage.")
                .defineInRange("damageMultiplier", 1.0, 0.01, 100.0);
        IMMEDIATE_DAMAGE = builder.comment("A single physical hit dealing at least this damage causes an immediate ragdoll.")
                .defineInRange("immediateDamage", 12.0, 0.1, 10000.0);
        INSTANT_FALL_DISTANCE = builder.comment("A fall this high causes an immediate ragdoll when it actually deals fall damage.")
                .defineInRange("instantFallDistance", 10.0, 3.0, 1000.0);
        MAX_LAUNCH_SPEED = builder.comment("Maximum launch speed in metres per second.")
                .defineInRange("maxLaunchSpeed", 24.0, 1.0, 128.0);
        builder.pop().push("decay");
        DECAY_DELAY = builder.comment("Ticks without another physical hit before accumulated impact starts draining.")
                .defineInRange("delayTicks", 20, 0, 1200);
        DECAY_PER_SECOND = builder.comment("Impact points removed each second after the delay.")
                .defineInRange("pointsPerSecond", 8.0, 0.1, 10000.0);
        builder.pop().push("recovery");
        RECOVERY_MIN_TICKS = builder.comment("Minimum ragdoll time before recovery when movement has slowed.")
                .defineInRange("minimumTicks", 20, 1, 1200);
        RECOVERY_MAX_TICKS = builder.comment("Maximum duration for a ragdoll caused by this addon.")
                .defineInRange("maximumTicks", 60, 1, 2400);
        RELEASE_SPEED = builder.comment("Recover after the minimum time once speed falls below this value in metres per second.")
                .defineInRange("releaseSpeed", 1.5, 0.0, 32.0);
        RECOVERY_GRACE = builder.comment("Ticks after getting up during which automatic impact reactions are suppressed.")
                .defineInRange("graceTicks", 30, 0, 1200);
        builder.pop();
        SPEC = builder.build();
    }

    public static boolean enabled() { return ENABLED.get(); }
    public static boolean affectCreative() { return AFFECT_CREATIVE.get(); }
    public static double instantFallDistance() { return INSTANT_FALL_DISTANCE.get(); }
    public static int recoveryMinTicks() { return RECOVERY_MIN_TICKS.get(); }
    public static int recoveryMaxTicks() { return Math.max(RECOVERY_MIN_TICKS.get(), RECOVERY_MAX_TICKS.get()); }
    public static double releaseSpeed() { return RELEASE_SPEED.get(); }
    public static double maxLaunchSpeed() { return MAX_LAUNCH_SPEED.get(); }

    public static ImpactMeter.Settings settings() {
        return new ImpactMeter.Settings(CAPACITY.get(), DAMAGE_MULTIPLIER.get(), IMMEDIATE_DAMAGE.get(),
                DECAY_DELAY.get(), DECAY_PER_SECOND.get(), RECOVERY_GRACE.get());
    }

    private ImpactConfig() {}
}
