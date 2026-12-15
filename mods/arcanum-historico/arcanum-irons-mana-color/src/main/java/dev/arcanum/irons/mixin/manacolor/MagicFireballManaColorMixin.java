package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Optional;

/** Attaches an immutable snapshot only to Iron's registered native MagicFireball type. */
@Mixin(value = MagicFireball.class, remap = false)
public abstract class MagicFireballManaColorMixin implements ManaCastColorCarrier {
    @Unique
    private Optional<ManaCastColor> arcanum$manaCastColor = Optional.empty();

    @Override
    public Optional<ManaCastColor> arcanum$getManaCastColor() {
        return arcanum$manaCastColor;
    }

    @Override
    public void arcanum$setManaCastColor(ManaCastColor color) {
        arcanum$manaCastColor = Optional.ofNullable(color);
    }
}
