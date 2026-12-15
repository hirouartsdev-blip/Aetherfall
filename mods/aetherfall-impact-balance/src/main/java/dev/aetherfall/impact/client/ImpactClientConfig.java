package dev.aetherfall.impact.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** The offset is a display preference only; it cannot change server impact or recovery rules. */
public final class ImpactClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SHOW_METER;
    public static final ModConfigSpec.IntValue HORIZONTAL_OFFSET;
    public static final ModConfigSpec.IntValue VERTICAL_OFFSET;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("hud");
        SHOW_METER = builder.comment("Show the orange impact meter while impact is above zero.")
                .define("showMeter", true);
        HORIZONTAL_OFFSET = builder.comment("Horizontal offset from the center of the screen, in GUI pixels.")
                .defineInRange("horizontalOffset", 0, -2048, 2048);
        VERTICAL_OFFSET = builder.comment("Vertical offset from the default position above the experience bar, in GUI pixels.")
                .defineInRange("verticalOffset", 0, -2048, 2048);
        builder.pop();
        SPEC = builder.build();
    }

    private ImpactClientConfig() {}
}
