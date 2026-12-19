package dev.arcanum.irons.nomanaskill;

import daripher.skilltree.data.reloader.SkillTreesReloader;
import daripher.skilltree.skill.PassiveSkill;
import daripher.skilltree.skill.bonus.player.AttributeBonus;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;

/** Describes magical progression, without making physical defenses require mana. */
public final class NoManaSkillRules {
    private static final Set<String> CASTER_ATTRIBUTES = Set.of("max_mana", "mana_regen", "spell_power",
            "cooldown_reduction", "cast_time_reduction", "cast_time", "casting_speed", "cast_speed",
            "mana_efficiency", "mana_cost", "summon_damage", "cast_movespeed", "evocation_spell_power",
            "fire_spell_power", "ice_spell_power", "lightning_spell_power", "holy_spell_power",
            "blood_spell_power", "ender_spell_power", "nature_spell_power", "eldritch_spell_power");

    public static boolean requiresMana(PassiveSkill skill) {
        if (skill.getTags().contains("arcanum_mana_required")) return true;
        for (var tree : SkillTreesReloader.getSkillTrees().values()) {
            if (isMagicTree(tree.getId()) && tree.getSkillIds().contains(skill.getId())) return true;
        }
        for (var bonus : skill.getBonuses()) {
            if (!(bonus instanceof AttributeBonus attributeBonus)) continue;
            ResourceLocation attribute = attributeBonus.getAttribute().unwrapKey().map(key -> key.location())
                    .orElseGet(() -> BuiltInRegistries.ATTRIBUTE.getKey(attributeBonus.getAttribute().value()));
            if (isCasterAttribute(attribute)) return true;
        }
        return false;
    }

    public static boolean isMagicTree(ResourceLocation tree) {
        if (!tree.getNamespace().equals("arcanum_visual_bridge")) return false;
        String path = tree.getPath();
        return path.startsWith("arcanum_element_") || path.equals("arcanum_schools")
                || path.equals("arcanum_wind_control");
    }

    public static boolean isCasterAttribute(ResourceLocation attribute) {
        if (attribute == null) return false;
        String path = attribute.getPath();
        // Resistance is valuable to a physical character and is deliberately allowed.
        if (path.contains("resist")) return false;
        if (attribute.getNamespace().equals("spell_power")) return true;
        if (attribute.getNamespace().equals("arcanum_visual_bridge"))
            return CASTER_ATTRIBUTES.contains(path) || path.contains("mana") || path.contains("spell_power")
                    || path.startsWith("wind_");
        if (attribute.getNamespace().equals("irons_spellbooks")) return CASTER_ATTRIBUTES.contains(path)
                || path.endsWith("_spell_power") || path.contains("mana");
        return false;
    }

    private NoManaSkillRules() {}
}
