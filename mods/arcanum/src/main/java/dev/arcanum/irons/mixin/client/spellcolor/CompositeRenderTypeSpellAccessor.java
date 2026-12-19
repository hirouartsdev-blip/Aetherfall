package dev.arcanum.irons.mixin.client.spellcolor;

import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
public interface CompositeRenderTypeSpellAccessor {
    @Accessor("state") RenderType.CompositeState arcanum$state();
}
