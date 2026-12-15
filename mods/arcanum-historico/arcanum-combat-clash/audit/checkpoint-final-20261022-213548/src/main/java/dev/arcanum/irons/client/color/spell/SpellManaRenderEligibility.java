package dev.arcanum.irons.client.color.spell;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;

/** Only native magic geometry; never mobs, summoned physical creatures, vanilla items or approved Fireballs. */
public final class SpellManaRenderEligibility {
    public static boolean accepts(Entity effect) {
        if (effect instanceof LivingEntity) return false;
        String name = effect.getClass().getName();
        if (name.equals("dev.arcanum.irons.spells.ArcanumFireballEntity")) return false;
        if (name.startsWith("io.redspace.ironsspellbooks.entity.spells.fireball.")) return false;
        if (name.contains(".summoned_weapons.") || name.contains(".thrown_item.") || name.contains(".thrown_spear.")) return false;
        return name.startsWith("io.redspace.ironsspellbooks.entity.spells.")
                || name.startsWith("net.raptorzizi.wind_spellbooks.entity.spells.")
                || name.startsWith("com.ironsable.entity.spells.")
                // An addon name alone cannot authorize recoloring unrelated mobs or item geometry.
                || SpellEffectColors.colorFor(effect).isPresent();
    }
    private SpellManaRenderEligibility() {}
}
