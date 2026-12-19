package dev.arcanum.irons.nomanaskill;

import net.minecraft.resources.ResourceLocation;

/** Covers long-term point cost rounding and the physical/magical boundary. */
public final class NoManaSkillProgressAcceptance {
    private static int checks;

    public static void main(String[] args) {
        double credit = 0, exactTotal = 0;
        long charged = 0;
        for (int i = 0; i < 2000; i++) {
            int base = 15 + i * 13;
            var quote = SkillPointCost.quote(base, 1.5, credit);
            credit = quote.nextCredit();
            charged += quote.experience();
            exactTotal += base / 1.5;
            require(quote.experience() >= 1, "positive native XP cost stays positive");
            require(credit >= 0 && credit < 1, "credit remains a fraction");
            require(charged >= exactTotal - 1.0e-6 && charged < exactTotal + 1.000001,
                    "total remains within one XP of the configured 50% progression advantage");
        }
        for (int base = 0; base < 1000; base++) {
            require(SkillPointCost.quote(base, 1, 0).experience() == base, "normal birth cost is unchanged");
            require(SkillPointCost.quote(base, 1.5, 0).experience() <= base, "no-mana never costs more");
        }
        require(SkillPointCost.quote(1, 1.5, 0).experience() == 1, "one XP cannot become a free point");
        require(SkillPointCost.quote(0, 1.5, 0).experience() == 0, "a server's explicit free points remain free");
        require(SkillPointCost.quote(15, Double.NaN, Double.NaN).experience() == 15, "invalid math inputs are safe");
        require(NoManaSkillRules.isMagicTree(id("arcanum_visual_bridge:arcanum_element_fire")), "element tree is magical");
        require(NoManaSkillRules.isMagicTree(id("arcanum_visual_bridge:arcanum_wind_control")), "wind control is magical");
        require(!NoManaSkillRules.isMagicTree(id("arcanum_visual_bridge:arcanum_core")), "core can contain physical defense");
        require(!NoManaSkillRules.isMagicTree(id("arcanum_visual_bridge:arcanum_weapons")), "weapons are physical");
        require(!NoManaSkillRules.isMagicTree(id("other_mod:arcanum_element_fire")), "foreign physical trees are not blocked by name");
        for (String attribute : new String[]{"max_mana", "mana_regen", "spell_power", "fire_spell_power", "summon_damage"})
            require(NoManaSkillRules.isCasterAttribute(id("irons_spellbooks:" + attribute)), "caster attribute requires mana");
        require(NoManaSkillRules.isCasterAttribute(id("spell_power:fire")), "Spell Engine power is magical");
        for (String attribute : new String[]{"generic.attack_damage", "generic.movement_speed", "generic.armor", "generic.max_health"})
            require(!NoManaSkillRules.isCasterAttribute(id("minecraft:" + attribute)), "physical stat is available");
        require(!NoManaSkillRules.isCasterAttribute(id("irons_spellbooks:fire_magic_resist")), "resistance is available to physical builds");
        require(NoManaSkillRules.isCasterAttribute(id("arcanum_visual_bridge:mana_access")), "mana access cannot be learned without mana");
        System.out.println("No-mana skill progression passed: checks=" + checks + " xpMultiplier=1.5 rounding=bounded magicalBoundary=true");
    }

    private static ResourceLocation id(String value) { return ResourceLocation.parse(value); }
    private static void require(boolean condition, String message) { checks++; if (!condition) throw new AssertionError(message); }
    private NoManaSkillProgressAcceptance() {}
}
