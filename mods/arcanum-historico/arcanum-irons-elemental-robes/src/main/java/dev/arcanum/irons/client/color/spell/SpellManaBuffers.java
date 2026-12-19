package dev.arcanum.irons.client.color.spell;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.mixin.client.spellcolor.CompositeRenderTypeSpellAccessor;
import dev.arcanum.irons.mixin.client.spellcolor.CompositeStateSpellAccessor;
import dev.arcanum.irons.mixin.client.spellcolor.TextureStateSpellAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Per-effect buffers preserve the original shader, blend/depth states, format, UV transforms and sorting. */
public final class SpellManaBuffers implements MultiBufferSource {
    private static final int MAX_TYPES = 384;
    private static final LinkedHashMap<Key, Remap> TYPES = new LinkedHashMap<>(16, .75f, true);
    private static final Set<RenderType> DIRTY_SPRITES = new LinkedHashSet<>();
    private final MultiBufferSource source;
    private final ManaCastColor color;

    public SpellManaBuffers(MultiBufferSource source, ManaCastColor color) { this.source = source; this.color = color; }

    @Override public VertexConsumer getBuffer(RenderType original) {
        Remap remap = remap(original, color.rgb());
        return new SpellManaVertexConsumer(source.getBuffer(remap.type()), color.rgb(), remap.textureRecolored());
    }

    private static Remap remap(RenderType original, int rgb) {
        Key key = new Key(original, rgb, null);
        Remap cached = TYPES.get(key);
        if (cached != null) return cached;
        if (!(original instanceof CompositeRenderTypeSpellAccessor accessor)) return new Remap(original, false);
        var state = (CompositeStateSpellAccessor) (Object) accessor.arcanum$state();
        RenderStateShard.EmptyTextureStateShard textureState = state.arcanum$textureState();
        List<SpellTextureBindings.Binding> bindings;
        if (textureState instanceof TextureStateSpellAccessor texture) {
            Optional<ResourceLocation> nativeTexture = texture.arcanum$texture();
            if (nativeTexture.isEmpty()) return new Remap(original, false);
            bindings = List.of(new SpellTextureBindings.Binding(0, nativeTexture.get(), texture.arcanum$blur(), texture.arcanum$mipmap()));
        } else if (textureState instanceof SpellTextureBindings multiple) {
            bindings = multiple.arcanum$spellTextures();
        } else return new Remap(original, false);
        List<SpellTextureBindings.Binding> replacements = new ArrayList<>();
        for (var binding : bindings) {
            ResourceLocation replacement = SpellManaTextures.recolor(binding.texture(), rgb);
            if (!replacement.equals(binding.texture()))
                replacements.add(new SpellTextureBindings.Binding(binding.unit(), replacement, binding.blur(), binding.mipmap()));
        }
        if (replacements.isEmpty()) return new Remap(original, false);
        RenderType decorated = new TextureRenderType(original, List.copyOf(replacements));
        Remap result = new Remap(decorated, true);
        if (TYPES.size() >= MAX_TYPES) TYPES.remove(TYPES.keySet().iterator().next());
        TYPES.put(key, result);
        return result;
    }

    private static final class TextureRenderType extends RenderType {
        private final RenderType original;
        TextureRenderType(RenderType original, List<SpellTextureBindings.Binding> replacements) {
            super("arcanum_mana_spell", original.format(), original.mode(), original.bufferSize(), original.affectsCrumbling(), original.sortOnUpload(),
                    () -> {
                        original.setupRenderState();
                        for (var replacement : replacements) {
                            Minecraft.getInstance().getTextureManager().getTexture(replacement.texture()).setFilter(replacement.blur(), replacement.mipmap());
                            RenderSystem.setShaderTexture(replacement.unit(), replacement.texture());
                        }
                    }, original::clearRenderState);
            this.original = original;
        }
        @Override public Optional<RenderType> outline() { return original.outline(); }
        @Override public boolean isOutline() { return original.isOutline(); }
    }

    /** An atlas sprite needs a recolored standalone image, otherwise its native blue/amber pixels multiply the mana tint. */
    public static VertexConsumer sprite(MultiBufferSource buffers, RenderType nativeType, TextureAtlasSprite sprite, ManaCastColor color) {
        ResourceLocation source = sprite.contents().name().withPath("textures/" + sprite.contents().name().getPath() + ".png");
        ResourceLocation replacement = SpellManaTextures.recolor(source, color.rgb());
        if (replacement.equals(source)) return new SpellManaVertexConsumer(buffers.getBuffer(nativeType), color.rgb(), false);
        Key key = new Key(nativeType, color.rgb(), source);
        Remap remap = TYPES.get(key);
        if (remap == null) {
            RenderType decorated = new TextureRenderType(nativeType, List.of(new SpellTextureBindings.Binding(0, replacement, false, false)));
            remap = new Remap(decorated, true);
            if (TYPES.size() >= MAX_TYPES) TYPES.remove(TYPES.keySet().iterator().next());
            TYPES.put(key, remap);
        }
        DIRTY_SPRITES.add(remap.type());
        return new SpellManaVertexConsumer(buffers.getBuffer(remap.type()), color.rgb(), true,
                sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1());
    }

    /** Direct addon callbacks flush their original type only, so the replacement sprite types need an explicit flush. */
    public static void flushSprites() {
        if (DIRTY_SPRITES.isEmpty()) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        DIRTY_SPRITES.forEach(buffers::endBatch);
        DIRTY_SPRITES.clear();
    }

    public static void clear() { TYPES.clear(); DIRTY_SPRITES.clear(); }
    private record Key(RenderType type, int rgb, ResourceLocation sprite) {}
    private record Remap(RenderType type, boolean textureRecolored) {}
}
