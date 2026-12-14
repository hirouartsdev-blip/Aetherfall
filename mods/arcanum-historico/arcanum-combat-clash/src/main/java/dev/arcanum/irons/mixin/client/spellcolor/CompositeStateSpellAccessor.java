package dev.arcanum.irons.mixin.client.spellcolor;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderType.CompositeState.class)
public interface CompositeStateSpellAccessor {
    @Accessor("textureState") RenderStateShard.EmptyTextureStateShard arcanum$textureState();
}
