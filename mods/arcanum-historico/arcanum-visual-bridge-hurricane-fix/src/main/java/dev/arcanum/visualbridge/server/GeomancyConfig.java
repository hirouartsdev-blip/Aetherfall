package dev.arcanum.visualbridge.server;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class GeomancyConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue WARNING_TICKS, STEP_TICKS, MAX_ACTIVE_PER_CASTER;
    public static final ModConfigSpec.DoubleValue MAX_PATH, MAX_HEIGHT, MAX_RADIUS, DAMAGE, AMP_DAMAGE, MAX_DAMAGE;
    static {
        var b = new ModConfigSpec.Builder();
        WARNING_TICKS = b.defineInRange("warning_ticks", 8, 4, 40);
        STEP_TICKS = b.defineInRange("step_ticks", 4, 3, 20);
        MAX_ACTIVE_PER_CASTER = b.defineInRange("max_active_per_caster", 2, 1, 8);
        MAX_PATH = b.defineInRange("maximum_path_blocks", 12.0, 2, 20);
        MAX_HEIGHT = b.defineInRange("maximum_spire_height", 2.5, 1, 4);
        MAX_RADIUS = b.defineInRange("maximum_attack_radius", 2.5, .5, 4);
        DAMAGE = b.defineInRange("base_damage", 5.0, 0, 20);
        AMP_DAMAGE = b.defineInRange("damage_per_amplify", 2.0, 0, 10);
        MAX_DAMAGE = b.comment("Caps base spell damage before the native Ars equipment/perk and damage-event pipeline.")
                .defineInRange("maximum_base_damage", 15.0, 0, 40);
        SPEC = b.build();
    }
    private GeomancyConfig() { }
}
