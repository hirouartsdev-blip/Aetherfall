package dev.arcanum.irons.hurricane.field;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Legacy Sable airflow controls, defined alongside the shared hurricane server settings. */
public final class HurricaneSableConfig {
    public static ModConfigSpec.DoubleValue SABLE_FORCE;
    public static ModConfigSpec.DoubleValue SABLE_AIR_SPEED;
    public static ModConfigSpec.DoubleValue SABLE_AIR_DRAG;

    /** Adds the existing keys to Arcanum's shared server spec, inside its current `hurricane` section. */
    public static void define(ModConfigSpec.Builder builder) {
        if (SABLE_FORCE != null) return;
        SABLE_FORCE = builder.comment("Legacy maximum force scale for Sable-backed hurricane targets.")
                .defineInRange("sableForce", 500.0, 50.0, 100000.0);
        SABLE_AIR_SPEED = builder.comment("Legacy target circulation speed in Sable simulation units.")
                .defineInRange("sableAirSpeed", 4.0, 0.5, 20.0);
        SABLE_AIR_DRAG = builder.comment("Legacy velocity relaxation for Sable-backed hurricane targets.")
                .defineInRange("sableAirDrag", 2.0, 0.1, 8.0);
    }

    private HurricaneSableConfig() { }
}
