package dev.arcanum.irons.client.color.spell;

import net.minecraft.resources.ResourceLocation;
import java.util.List;

/** Captured immutable texture units of native multi-texture states, including Portal's two samplers. */
public interface SpellTextureBindings {
    List<Binding> arcanum$spellTextures();
    record Binding(int unit, ResourceLocation texture, boolean blur, boolean mipmap) {}
}
