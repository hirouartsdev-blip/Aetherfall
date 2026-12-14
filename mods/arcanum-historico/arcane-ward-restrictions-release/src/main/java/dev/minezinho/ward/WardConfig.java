package dev.minezinho.ward;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WardConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue DEFAULT_RADIUS, MAX_RADIUS, MAX_PER_OWNER;
    public static final ModConfigSpec.DoubleValue CAPACITY, REFERENCE_MANA, HOURS;
    static {
        var b = new ModConfigSpec.Builder();
        DEFAULT_RADIUS = b.comment("Starting radius in blocks.").defineInRange("defaultRadius", 96, 8, 256);
        MAX_RADIUS = b.comment("Hard radius limit; server authoritative.").defineInRange("maxRadius", 256, 8, 512);
        CAPACITY = b.comment("Stored Iron mana, never multiplied on deposit.").defineInRange("manaCapacity", 1600.0, 1.0, 1000000.0);
        REFERENCE_MANA = b.comment("Mana required for referenceHours at defaultRadius. Two ordinary 100-mana pools = 200.").defineInRange("referenceMana", 200.0, 1.0, 1000000.0);
        HOURS = b.comment("Real hours for referenceMana at defaultRadius. Mana drains in unloaded chunks and while the server is stopped.").defineInRange("referenceHours", 8.0, 0.01, 720.0);
        MAX_PER_OWNER = b.defineInRange("maxTotemsPerOwnerPerDimension", 4, 1, 32);
        SPEC = b.build();
    }
    private WardConfig() {}
}
