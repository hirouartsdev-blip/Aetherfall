package dev.arcanum.irons.combatclash;

import net.neoforged.neoforge.common.ModConfigSpec;

/** All contest rules are read on the authoritative server. */
public final class CombatClashConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.IntValue WINDOW_TICKS, DURATION_TICKS, COOLDOWN_TICKS, STAGGER_TICKS, MIN_PULSE_TICKS;
    public static final ModConfigSpec.DoubleValue PULSE_STRENGTH, MAX_DISTANCE, PUSH_DISTANCE, PUSH_STEP;
    static {
        var b = new ModConfigSpec.Builder();
        ENABLED = b.comment("Enable simultaneous weapon clashes. Both players need the clash network channel.").define("enabled", true);
        WINDOW_TICKS = b.comment("Server ticks allowed between opposing attack windows; 20 ticks = one second.").defineInRange("windowTicks", 4, 1, 8);
        DURATION_TICKS = b.defineInRange("durationTicks", 80, 30, 160);
        COOLDOWN_TICKS = b.defineInRange("cooldownTicks", 100, 40, 1200);
        STAGGER_TICKS = b.defineInRange("staggerTicks", 18, 4, 40);
        MIN_PULSE_TICKS = b.comment("At most one accepted press per this many server ticks; held buttons do not repeat.").defineInRange("minimumPulseTicks", 2, 2, 10);
        PULSE_STRENGTH = b.defineInRange("pulseStrength", .12, .02, .3);
        MAX_DISTANCE = b.defineInRange("maximumDistance", 3.3, 1.5, 4.5);
        PUSH_DISTANCE = b.comment("Maximum shared displacement from the starting clash anchors, in blocks. Zero disables pressure movement.")
            .defineInRange("pressurePushDistance", .35, 0, .75);
        PUSH_STEP = b.comment("Maximum shared pressure movement per server tick, in blocks. Every step requires safe floor and collision for both actors.")
            .defineInRange("pressurePushStep", .0125, 0, .0125);
        SPEC = b.build();
    }
    private CombatClashConfig() {}
}
