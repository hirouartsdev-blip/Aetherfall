package dev.arcanum.irons.client.armedguard;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Display and input preferences cannot alter the server's guard strength. */
public final class ArmedGuardClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue USE_RIGHT_MOUSE;
    public static final ModConfigSpec.BooleanValue SHOW_METER;
    public static final ModConfigSpec.IntValue HORIZONTAL_OFFSET;
    public static final ModConfigSpec.IntValue VERTICAL_OFFSET;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("input");
        USE_RIGHT_MOUSE = builder.comment("Hold right mouse to guard with an eligible weapon while aiming at air or an entity. Native item use and block interaction take priority. The separately configurable Guard key also works.")
                .define("useRightMouse", true);
        builder.pop().push("hud");
        SHOW_METER = builder.define("showMeter", true);
        HORIZONTAL_OFFSET = builder.comment("Horizontal offset from the screen center, in GUI pixels.")
                .defineInRange("horizontalOffset", 0, -2048, 2048);
        VERTICAL_OFFSET = builder.comment("Vertical offset from the safe position eight pixels above the default orange impact bar.")
                .defineInRange("verticalOffset", 0, -2048, 2048);
        builder.pop();
        SPEC = builder.build();
    }

    private ArmedGuardClientConfig() {}
}
