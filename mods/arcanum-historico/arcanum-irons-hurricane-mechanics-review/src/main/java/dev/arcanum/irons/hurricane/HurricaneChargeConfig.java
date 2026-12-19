package dev.arcanum.irons.hurricane;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Timing controls for the book-only hold/release bridge; mana stays in Iron's config. */
public final class HurricaneChargeConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue REQUIRED_TICKS, TIMEOUT_TICKS, KEEPALIVE_TICKS;
    static {
        var b = new ModConfigSpec.Builder();
        b.push("hurricaneCharge");
        REQUIRED_TICKS = b.comment("Server ticks before release may launch. Further holding does not scale power or price.")
                .defineInRange("requiredTicks", 12, 1, 600);
        TIMEOUT_TICKS = b.comment("Safety deadline: reaching it cancels without payment or launch.")
                .defineInRange("timeoutTicks", 600, 1, 1200);
        KEEPALIVE_TICKS = b.comment("Missing held-input refresh cancels; a timeout never means release.")
                .defineInRange("keepaliveTicks", 30, 10, 200);
        b.pop();
        SPEC = b.build();
    }
    private HurricaneChargeConfig() { }
}
