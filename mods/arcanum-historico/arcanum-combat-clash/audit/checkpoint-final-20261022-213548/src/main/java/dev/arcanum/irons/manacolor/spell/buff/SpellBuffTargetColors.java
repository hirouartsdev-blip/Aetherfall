package dev.arcanum.irons.manacolor.spell.buff;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;

/** Buff metadata is separate from entity body color. */
public interface SpellBuffTargetColors {
    Map<ResourceLocation, ManaCastColor> arcanum$getBuffSnapshots();
    void arcanum$setBuffSnapshots(Map<ResourceLocation, ManaCastColor> snapshots);
}
