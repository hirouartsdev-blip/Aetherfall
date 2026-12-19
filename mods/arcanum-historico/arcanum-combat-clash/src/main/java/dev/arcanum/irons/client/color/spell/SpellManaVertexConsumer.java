package dev.arcanum.irons.client.color.spell;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormatElement;

/** Changes only vertex RGB; positions, UVs, native alpha, light, normals and overlay are forwarded. */
public final class SpellManaVertexConsumer implements VertexConsumer {
    private final VertexConsumer delegate;
    private final int rgb;
    private final boolean textureRecolored;
    private final float u0, v0, uScale, vScale;

    public SpellManaVertexConsumer(VertexConsumer delegate, int rgb, boolean textureRecolored) {
        this(delegate, rgb, textureRecolored, 0, 0, 1, 1);
    }

    public SpellManaVertexConsumer(VertexConsumer delegate, int rgb, boolean textureRecolored,
                                   float u0, float v0, float u1, float v1) {
        this.delegate = delegate;
        this.rgb = rgb;
        this.textureRecolored = textureRecolored;
        this.u0 = u0; this.v0 = v0; this.uScale = 1 / (u1 - u0); this.vScale = 1 / (v1 - v0);
    }

    @Override public VertexConsumer addVertex(float x, float y, float z) { delegate.addVertex(x, y, z); return this; }
    @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        int value = SpellManaPalette.recolorVertexRgb(red << 16 | green << 8 | blue, rgb, textureRecolored);
        delegate.setColor(value >>> 16 & 255, value >>> 8 & 255, value & 255, alpha);
        return this;
    }
    @Override public VertexConsumer setUv(float u, float v) { delegate.setUv((u-u0)*uScale, (v-v0)*vScale); return this; }
    @Override public VertexConsumer setUv1(int u, int v) { delegate.setUv1(u, v); return this; }
    @Override public VertexConsumer setUv2(int u, int v) { delegate.setUv2(u, v); return this; }
    @Override public VertexConsumer setNormal(float x, float y, float z) { delegate.setNormal(x, y, z); return this; }
    @Override public VertexConsumer misc(VertexFormatElement element, int... rawData) { delegate.misc(element, rawData); return this; }
}
