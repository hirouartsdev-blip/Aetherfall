package dev.arcanum.irons.combatclash.slam;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class GroundSlamConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED, PVP;
    public static final ModConfigSpec.IntValue COOLDOWN, CHARGE_MIN_TICKS, CHARGE_FULL_TICKS, CHARGE_MAX_HOLD_TICKS, PLUNGE_WINDOW_TICKS;
    public static final ModConfigSpec.DoubleValue RADIUS, CUT_RANGE, CUT_ARC, PUNCH_RADIUS, DAMAGE_MULTIPLIER, DAMAGE_CAP, PLUNGE_MIN_PITCH;
    static {
        var b = new ModConfigSpec.Builder();
        b.comment("Ground slam is a physical skill. All hits, eligibility and cooldowns are decided by the server.",
                "Ground fragments are client render effects; blocks are never replaced and no drops are created.").push("groundSlam");
        ENABLED = b.define("enabled", true);
        PVP = b.comment("Also requires the server's PvP setting and normal player/team permission.")
                .define("allowPvp", true);
        COOLDOWN = b.defineInRange("cooldownTicks", 160, 40, 72000);
        CHARGE_MIN_TICKS = b.comment("Short jump presses retain a normal vanilla jump on release. A hold needs this many server ticks.")
                .defineInRange("minimumChargeTicks", 6, 3, 20);
        CHARGE_FULL_TICKS = b.defineInRange("fullChargeTicks", 20, 6, 60);
        CHARGE_MAX_HOLD_TICKS = b.comment("Safety timeout; reaching full charge never launches automatically.")
                .defineInRange("maximumHoldTicks", 120, 30, 240);
        PLUNGE_WINDOW_TICKS = b.comment("After a charged launch, an airborne attack looking down must arrive inside this window. Never auto-plunge.")
                .defineInRange("plungeWindowTicks", 12, 4, 40);
        PLUNGE_MIN_PITCH = b.comment("Minecraft pitch is positive looking down; 90 is straight down.")
                .defineInRange("plungeMinimumDownPitch", 50., 25., 85.);
        RADIUS = b.defineInRange("radius", 3.25, 1., 6.);
        CUT_RANGE = b.comment("Short/medium blades use a frontal descending cut with no block debris. Also capped by the native Better Combat weapon range.")
                .defineInRange("descendingCutRange", 2.6, 1., 4.);
        CUT_ARC = b.defineInRange("descendingCutArcDegrees", 100., 30., 160.);
        PUNCH_RADIUS = b.comment("Bare hands and fist weapons strike the ground in a smaller area.")
                .defineInRange("groundPunchRadius", 2.0, 1., 3.);
        DAMAGE_MULTIPLIER = b.defineInRange("weaponDamageMultiplier", .90, .1, 5.);
        DAMAGE_CAP = b.comment("Hard cap before distance falloff and vanilla armor/resistance.")
                .defineInRange("maximumDamage", 24., 1., 100.);
        b.pop(); SPEC = b.build();
    }
    private GroundSlamConfig() {}
}
