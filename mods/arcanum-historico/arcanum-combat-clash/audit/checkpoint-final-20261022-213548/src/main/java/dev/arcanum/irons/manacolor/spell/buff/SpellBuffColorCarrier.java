package dev.arcanum.irons.manacolor.spell.buff;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.world.effect.MobEffectInstance;
import java.util.Optional;

public interface SpellBuffColorCarrier {
    Optional<ManaCastColor> arcanum$getBuffColor();
    void arcanum$setBuffColor(ManaCastColor color);
    MobEffectInstance arcanum$getHiddenManaEffect();
}
