package dev.arcanum.irons.manabirth;

import net.neoforged.neoforge.common.ModConfigSpec;

/** World-owned server settings. Changing the distribution never rerolls an existing profile. */
public final class ManaBirthConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue NO_MANA_WEIGHT, WEAK_WEIGHT, COMMON_WEIGHT,
            HIGH_WEIGHT, EXCEPTIONAL_WEIGHT, NO_MANA_DAMAGE_BONUS, NO_MANA_SPEED_BONUS,
            NO_MANA_POINT_GAIN_MULTIPLIER;
    public static final ModConfigSpec.IntValue WEAK_MIN, WEAK_MAX, COMMON_MIN, COMMON_MAX,
            HIGH_MIN, HIGH_MAX, EXCEPTIONAL_MIN, EXCEPTIONAL_MAX;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Natural mana is assigned once per UUID and world. Existing characters keep their saved potential.",
                "Weights are relative and normalized. Defaults total 100: 0.5% no mana, 15% weak, 78% common, 5% high, 1.5% exceptional.",
                "If all weights are zero, the default distribution is used.").push("birth");
        NO_MANA_WEIGHT = builder.defineInRange("noManaWeight", 0.5, 0, 10000);
        WEAK_WEIGHT = builder.defineInRange("weakWeight", 15.0, 0, 10000);
        COMMON_WEIGHT = builder.defineInRange("commonWeight", 78.0, 0, 10000);
        HIGH_WEIGHT = builder.defineInRange("highWeight", 5.0, 0, 10000);
        EXCEPTIONAL_WEIGHT = builder.defineInRange("exceptionalWeight", 1.5, 0, 10000);
        WEAK_MIN = builder.defineInRange("weakMinimum", 20, 1, 1000000);
        WEAK_MAX = builder.defineInRange("weakMaximum", 79, 1, 1000000);
        COMMON_MIN = builder.defineInRange("commonMinimum", 80, 1, 1000000);
        COMMON_MAX = builder.defineInRange("commonMaximum", 200, 1, 1000000);
        HIGH_MIN = builder.defineInRange("highMinimum", 201, 1, 1000000);
        HIGH_MAX = builder.defineInRange("highMaximum", 500, 1, 1000000);
        EXCEPTIONAL_MIN = builder.defineInRange("exceptionalMinimum", 501, 1, 1000000);
        EXCEPTIONAL_MAX = builder.defineInRange("exceptionalMaximum", 1000, 1, 1000000);
        builder.pop().comment("Compensation for characters permanently born without mana.",
                "Damage and movement bonuses multiply the physical attack/movement attributes. No mana is granted.").push("noMana");
        NO_MANA_DAMAGE_BONUS = builder.defineInRange("physicalDamageBonus", 0.30, 0, 10);
        NO_MANA_SPEED_BONUS = builder.defineInRange("movementSpeedBonus", 0.15, 0, 2);
        NO_MANA_POINT_GAIN_MULTIPLIER = builder.comment("1.5 grants 50% faster Passive Skill Tree point progression.")
                .defineInRange("skillPointGainMultiplier", 1.5, 1, 10);
        builder.pop();
        SPEC = builder.build();
    }

    public static ManaBirthDistribution distribution() {
        double none = NO_MANA_WEIGHT.get(), weak = WEAK_WEIGHT.get(), common = COMMON_WEIGHT.get(),
                high = HIGH_WEIGHT.get(), exceptional = EXCEPTIONAL_WEIGHT.get();
        if (none + weak + common + high + exceptional <= 0) return ManaBirthDistribution.DEFAULT;
        return new ManaBirthDistribution(none, weak, common, high, exceptional,
                range(WEAK_MIN, WEAK_MAX), range(COMMON_MIN, COMMON_MAX),
                range(HIGH_MIN, HIGH_MAX), range(EXCEPTIONAL_MIN, EXCEPTIONAL_MAX));
    }

    private static ManaBirthDistribution.Range range(ModConfigSpec.IntValue low, ModConfigSpec.IntValue high) {
        return new ManaBirthDistribution.Range(Math.min(low.get(), high.get()), Math.max(low.get(), high.get()));
    }

    private ManaBirthConfig() {}
}
