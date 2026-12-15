package dev.arcanum.visualbridge.progression;

import net.neoforged.neoforge.common.ModConfigSpec;
import java.util.List;

public final class ManaConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue REVEAL_DURATION, REVEAL_COOLDOWN;
    public static final ModConfigSpec.DoubleValue AFFINITY_DISCOUNT, MAX_DISCOUNT, REVEAL_SCALE;
    public static final ModConfigSpec.DoubleValue CAST_COST_MULTIPLIER;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> RECIPE_COST_MULTIPLIERS;
    public static final ModConfigSpec.DoubleValue NO_MANA_CHANCE, ABOVE_CHANCE, HIGH_CHANCE, GOD_CHANCE, TAIL_STRENGTH;
    static {
        var b = new ModConfigSpec.Builder();
        b.push("origin");
        b.comment("Rolls only when a UUID first joins this world. Changing these does not reroll existing players.",
                "Categories have no fixed mana reserves. Potential is continuous, relative to the Ars starting reserve.");
        NO_MANA_CHANCE = b.defineInRange("permanentlyManaLessChance", 0.01, 0.0, 1.0);
        ABOVE_CHANCE = b.defineInRange("aboveAverageChanceAmongManaUsers", 0.099, 0.0, 0.5);
        HIGH_CHANCE = b.defineInRange("highChanceAmongManaUsers", 0.00099, 0.0, 0.1);
        GOD_CHANCE = b.defineInRange("godChanceAmongManaUsers", 0.00001, 0.0, 0.01);
        TAIL_STRENGTH = b.defineInRange("continuousPotentialTailStrength", 0.05, 0.001, 1.0);
        AFFINITY_DISCOUNT = b.defineInRange("naturalAffinityDiscount", 0.05, 0, 0.2);
        MAX_DISCOUNT = b.defineInRange("maximumArcanumDiscount", 0.50, 0, 0.8);
        b.pop().push("cost");
        CAST_COST_MULTIPLIER = b.comment("Server-player Ars casting cost after equipment and Arcanum discounts.",
                "Default 1.0 preserves existing costs. Does not create another mana reserve.")
                .defineInRange("castCostMultiplier", 1.0, 0.1, 10.0);
        RECIPE_COST_MULTIPLIERS = b.comment("Optional exact-recipe overrides of castCostMultiplier; first matching entry wins.",
                "Format: namespace:glyph_form,namespace:glyph_effect,namespace:glyph_augment=1.25",
                "Include every glyph in order, including repeated modifiers. No wildcard or visual-action inference.",
                "Factors must be finite and between 0.1 and 10.0. Empty list preserves the fallback multiplier.",
                "Example: ars_nouveau:glyph_projectile,arcanum_visual_bridge:glyph_hurricane,ars_nouveau:glyph_ignite=1.25")
                .defineListAllowEmpty("recipeCostMultipliers", List.<String>of(), () -> "", ManaCostPolicy::validRule);
        b.pop().push("spirit");
        REVEAL_DURATION = b.defineInRange("revealDurationTicks", 100, 40, 300);
        REVEAL_COOLDOWN = b.defineInRange("revealCooldownTicks", 200, 100, 1200);
        REVEAL_SCALE = b.defineInRange("maximumRevealScale", 8.0, 1.0, 12.0);
        b.pop(); SPEC = b.build();
    }
    private ManaConfig() {}
}
