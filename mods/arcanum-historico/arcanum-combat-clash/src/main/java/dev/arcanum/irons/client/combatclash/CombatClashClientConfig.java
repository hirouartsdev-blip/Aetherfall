package dev.arcanum.irons.client.combatclash;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class CombatClashClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue IDLE_STANCES, SHOW_METER;
    public static final ModConfigSpec.IntValue HORIZONTAL_OFFSET, VERTICAL_OFFSET;
    static {
        var b = new ModConfigSpec.Builder();
        IDLE_STANCES = b.comment("Original weapon category poses. Better Combat swings and item use take priority.").define("idleStances", true);
        SHOW_METER = b.define("showMeter", true);
        HORIZONTAL_OFFSET = b.defineInRange("horizontalOffset", 0, -2048, 2048);
        VERTICAL_OFFSET = b.defineInRange("verticalOffset", 0, -2048, 2048);
        SPEC = b.build();
    }
    private CombatClashClientConfig() {}
}
