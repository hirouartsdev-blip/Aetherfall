package dev.arcanum.visualbridge.server;

import dev.arcanum.visualbridge.common.spell.CrushRules;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Ground-mark sizing for the delayed creature impact; Ars still owns damage and mana. */
public final class CrushConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue BASE_RADIUS, RADIUS_PER_AOE, MAX_RADIUS;
    static {
        var builder = new ModConfigSpec.Builder().push("crush");
        BASE_RADIUS = builder.comment("Ground mark radius before Area of Effect augments.")
                .defineInRange("baseMarkRadius", 0.85, 0.25, 4.0);
        RADIUS_PER_AOE = builder.defineInRange("radiusPerAoe", 1.0, 0.0, 4.0);
        MAX_RADIUS = builder.comment("Maximum escape-circle radius. The server can tune this independently from Ars damage.")
                .defineInRange("maximumMarkRadius", 5.0, 0.5, 12.0);
        builder.pop();
        SPEC = builder.build();
    }
    private CrushConfig() {}
}
