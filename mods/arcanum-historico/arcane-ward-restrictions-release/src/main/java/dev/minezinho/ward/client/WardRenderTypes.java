package dev.minezinho.ward.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

import static net.minecraft.client.renderer.RenderStateShard.COLOR_WRITE;
import static net.minecraft.client.renderer.RenderStateShard.LEQUAL_DEPTH_TEST;
import static net.minecraft.client.renderer.RenderStateShard.NO_CULL;
import static net.minecraft.client.renderer.RenderStateShard.NO_LIGHTMAP;
import static net.minecraft.client.renderer.RenderStateShard.NO_OVERLAY;
import static net.minecraft.client.renderer.RenderStateShard.NO_TEXTURE;
import static net.minecraft.client.renderer.RenderStateShard.OVERLAY;
import static net.minecraft.client.renderer.RenderStateShard.PARTICLES_TARGET;
import static net.minecraft.client.renderer.RenderStateShard.POSITION_COLOR_SHADER;
import static net.minecraft.client.renderer.RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER;
import static net.minecraft.client.renderer.RenderStateShard.TRANSLUCENT_TRANSPARENCY;

/** Both passes explicitly restore the Fabulous particles target when rendering after particles. */
public final class WardRenderTypes {
    /** One sorted, double-sided shell; position/color avoids the entity-emissive fog and lighting path. */
    public static final RenderType BARRIER=RenderType.create(
        "arcane_ward_barrier",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,262144,false,true,
        RenderType.CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTextureState(NO_TEXTURE)
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setCullState(NO_CULL)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setLightmapState(NO_LIGHTMAP)
            .setOverlayState(NO_OVERLAY)
            .setOutputState(PARTICLES_TARGET)
            .createCompositeState(false));

    private static final Function<ResourceLocation,RenderType> MANA_MOTES=Util.memoize(texture->RenderType.create(
        "arcane_ward_mana_motes",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,1536,false,true,
        RenderType.CompositeState.builder()
            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
            .setTextureState(new RenderStateShard.TextureStateShard(texture,false,false))
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setCullState(NO_CULL)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            // Match vanilla entityTranslucentEmissive: overlay is bound, while no lightmap is sampled.
            .setLightmapState(NO_LIGHTMAP)
            .setOverlayState(OVERLAY)
            .setOutputState(PARTICLES_TARGET)
            .createCompositeState(false)));

    public static RenderType manaMotes(ResourceLocation texture){return MANA_MOTES.apply(texture);}
    private WardRenderTypes(){}
}
