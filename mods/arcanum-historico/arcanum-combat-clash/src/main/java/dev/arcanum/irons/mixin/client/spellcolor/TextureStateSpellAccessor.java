package dev.arcanum.irons.mixin.client.spellcolor;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Optional;

@Mixin(RenderStateShard.TextureStateShard.class)
public interface TextureStateSpellAccessor {
    @Accessor("texture") Optional<ResourceLocation> arcanum$texture();
    @Accessor("blur") boolean arcanum$blur();
    @Accessor("mipmap") boolean arcanum$mipmap();
}
