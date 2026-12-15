package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import java.util.Optional;

/** Immutable cast snapshot carried by eligible magic effects; null clears invalid save/network data. */
public interface SpellEffectColorCarrier {
    Optional<ManaCastColor> arcanum$getSpellEffectColor();
    void arcanum$setSpellEffectColor(ManaCastColor color);
}
