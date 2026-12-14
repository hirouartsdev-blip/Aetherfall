package dev.arcanum.irons.manacolor.spell.buff;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import io.redspace.ironsspellbooks.registries.MobEffectRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import java.util.Optional;

/** Source selection for the Echoing Strikes hologram only; never an entity body-color fallback. */
public final class EchoingStrikesLayerColors {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "echoing_strikes");

    public static Optional<ManaCastColor> snapshot(LivingEntity subject) {
        if (subject == null) return Optional.empty();
        var effect = subject.getEffect(MobEffectRegistry.ECHOING_STRIKES);
        if (effect instanceof SpellBuffColorCarrier carrier) {
            var color = carrier.arcanum$getBuffColor();
            if (color.isPresent()) return color;
        }
        if (subject instanceof SpellBuffTargetColors target) {
            ManaCastColor color = target.arcanum$getBuffSnapshots().get(ID);
            if (color != null) return Optional.of(color);
        }
        return SpellCastColors.forClientCast(subject.getUUID(), ID)
                .filter(color -> color.casterId().equals(subject.getUUID()));
    }
    private EchoingStrikesLayerColors() { }
}
