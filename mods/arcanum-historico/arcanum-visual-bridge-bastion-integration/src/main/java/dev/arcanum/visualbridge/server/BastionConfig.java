package dev.arcanum.visualbridge.server;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Physical parameters only. The Ars glyph configuration owns mana and native augment costs. */
public final class BastionConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue WARNING, RISE, CRUMBLE, BASE_DURATION, EXTEND_DURATION, MAX_DURATION, MAX_ACTIVE;
    public static final ModConfigSpec.DoubleValue BASE_HEALTH, AMP_HEALTH, MAX_HEALTH, MIN_IMPACT;
    static {
        var b = new ModConfigSpec.Builder();
        WARNING = b.defineInRange("warning_ticks", 8, 4, 40);
        RISE = b.defineInRange("rise_ticks", 10, 4, 40);
        CRUMBLE = b.defineInRange("crumble_ticks", 8, 4, 40);
        BASE_DURATION = b.defineInRange("base_duration_ticks", 160, 20, 1200);
        EXTEND_DURATION = b.defineInRange("ticks_per_extend_time", 80, 0, 600);
        MAX_DURATION = b.defineInRange("maximum_duration_ticks", 600, 20, 2400);
        MAX_ACTIVE = b.defineInRange("max_bastions_per_caster", 2, 1, 8);
        BASE_HEALTH = b.defineInRange("base_plate_health", 12.0, 1, 100);
        AMP_HEALTH = b.defineInRange("health_per_amplify", 4.0, 0, 40);
        MAX_HEALTH = b.defineInRange("maximum_plate_health", 40.0, 1, 200);
        MIN_IMPACT = b.comment("Minimum wear from a utility or unknown projectile that hits a solid plate.")
                .defineInRange("minimum_projectile_wear", 1.0, .1, 20);
        SPEC = b.build();
    }
    private BastionConfig() { }
}
