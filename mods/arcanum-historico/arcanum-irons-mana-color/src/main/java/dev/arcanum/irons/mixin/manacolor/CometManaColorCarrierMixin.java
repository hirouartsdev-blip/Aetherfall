package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import io.redspace.ironsspellbooks.entity.spells.comet.Comet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Optional;

/** Adds the existing mana snapshot contract only to Iron's Comet projectile. */
@Mixin(value = Comet.class, remap = false)
public abstract class CometManaColorCarrierMixin implements ManaCastColorCarrier {
    @Unique
    private ManaCastColor arcanum$cometManaCastColor;

    @Override
    @Unique
    public Optional<ManaCastColor> arcanum$getManaCastColor() {
        return Optional.ofNullable(arcanum$cometManaCastColor);
    }

    @Override
    @Unique
    public void arcanum$setManaCastColor(ManaCastColor color) {
        arcanum$cometManaCastColor = color;
    }
}
