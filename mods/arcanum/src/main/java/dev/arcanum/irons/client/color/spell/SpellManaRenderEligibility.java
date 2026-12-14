package dev.arcanum.irons.client.color.spell;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;

/** Only native magic geometry; never mobs, summoned physical creatures, vanilla items or approved Fireballs. */
public final class SpellManaRenderEligibility {
    public static boolean accepts(Entity effect) {
        // Living-bodied magic constructs (Wisp, Spectral Hammer, Firefly Swarm, Void Tentacles, Roots)
        // are recolored only with their own server snapshot; real mobs and summons never are.
        if (effect instanceof LivingEntity) return SpellEffectColors.livingSpellEffect(effect) && SpellEffectColors.colorFor(effect).isPresent();
        String name = effect.getClass().getName();
        if (name.equals("dev.arcanum.irons.spells.ArcanumFireballEntity")) return false;
        // Only the large Fireball has its own approved texture pipeline. SmallMagicFireball (Blaze Storm,
        // Flaming Barrage) lives in the same package and must take the generic mana recolor.
        if (name.equals("io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball")) return false;
        if (name.contains(".summoned_weapons.") || name.contains(".thrown_item.") || name.contains(".thrown_spear.")) return false;
        return name.startsWith("io.redspace.ironsspellbooks.entity.spells.")
                || name.startsWith("net.raptorzizi.wind_spellbooks.entity.spells.")
                || name.startsWith("com.ironsable.entity.spells.")
                // An addon name alone cannot authorize recoloring unrelated mobs or item geometry.
                || SpellEffectColors.colorFor(effect).isPresent();
    }
    private SpellManaRenderEligibility() {}
}
