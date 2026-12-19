package dev.arcanum.irons.manacolor;

import java.util.Optional;

/** Per-entity cast snapshot carrier added only to Iron's MagicFireball by a mixin. */
public interface ManaCastColorCarrier {
    Optional<ManaCastColor> arcanum$getManaCastColor();
    void arcanum$setManaCastColor(ManaCastColor color);
}
