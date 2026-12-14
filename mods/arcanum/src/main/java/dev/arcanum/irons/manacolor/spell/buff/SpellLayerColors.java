package dev.arcanum.irons.manacolor.spell.buff;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import java.util.Optional;

/**
 * Color sources for visuals Iron's draws on the caster's own body (render layers and ambient
 * particles). Only server-authored snapshots are used, never the local viewer's color.
 */
public final class SpellLayerColors {
    /** The buff snapshot of one native effect (Evasion, Charged, Angel Wings...). */
    public static Optional<ManaCastColor> effect(LivingEntity subject, ResourceLocation effectId) {
        if (subject == null || effectId == null) return Optional.empty();
        for (MobEffectInstance instance : subject.getActiveEffects()) {
            if (!effectId.equals(SpellBuffColors.id(instance))) continue;
            var color = ((SpellBuffColorCarrier) instance).arcanum$getBuffColor();
            if (color.isPresent()) return color;
        }
        if (subject instanceof SpellBuffTargetColors target) {
            ManaCastColor color = target.arcanum$getBuffSnapshots().get(effectId);
            if (color != null) return Optional.of(color);
        }
        return Optional.empty();
    }

    /** The color of the spell the subject is currently casting (charge-up visuals). */
    public static Optional<ManaCastColor> casting(LivingEntity subject, String spellId) {
        if (subject == null || spellId == null || spellId.isEmpty()) return Optional.empty();
        ResourceLocation id = ResourceLocation.tryParse(spellId);
        if (id == null || !SpellEffectColors.supportsSpell(id)) return Optional.empty();
        return SpellCastColors.forClientCast(subject.getUUID(), id).or(() -> SpellCastColors.forClientCaster(subject.getUUID()));
    }

    /** The caster's synchronized personal profile (lingering spell states such as Burning Dash). */
    public static Optional<ManaCastColor> caster(LivingEntity subject) {
        return subject == null ? Optional.empty() : SpellCastColors.forClientCaster(subject.getUUID());
    }

    public static ResourceLocation iron(String path) { return ResourceLocation.fromNamespaceAndPath("irons_spellbooks", path); }
    private SpellLayerColors() { }
}
