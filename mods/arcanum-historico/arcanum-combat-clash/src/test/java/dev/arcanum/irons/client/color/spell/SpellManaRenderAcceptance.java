package dev.arcanum.irons.client.color.spell;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import java.util.UUID;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** CPU acceptance: transparency, detail, vertex metadata and nested owner isolation. No graphics context needed. */
public final class SpellManaRenderAcceptance {
    public static void main(String[] args) throws Exception {
        int cyan = 0x22ccff;
        int detailPixels = 0;
        for (int alpha = 0; alpha < 256; alpha++) for (int brightness = 0; brightness < 256; brightness += 7) {
            int nativePixel = alpha << 24 | brightness << 16 | brightness << 8 | brightness;
            int colored = SpellManaPalette.recolorAbgr(nativePixel, cyan);
            require(colored >>> 24 == alpha, "Native texture alpha changed");
            if (alpha > 0) require(maxRgb(colored) == brightness, "Texture lighting/shading flattened");
            if (brightness > 8 && alpha > 0) require((colored & 255) < (colored >>> 16 & 255), "Neutral wind was not colored");
            detailPixels++;
        }
        int a = SpellManaPalette.recolorRgb(0xe8a840, cyan), b = SpellManaPalette.recolorRgb(0xe840a8, cyan);
        require(a != b, "Source hue variations lost");
        Recording sink = new Recording();
        VertexConsumer blue = new SpellManaVertexConsumer(sink, cyan, false);
        blue.addVertex(1.25f, 2.5f, 3.75f).setColor(245, 245, 245, 37).setUv(.12f, .91f).setUv1(3, 4).setUv2(240, 241).setNormal(.2f, .5f, .7f);
        require(sink.alpha == 37 && sink.x == 1.25f && sink.u == .12f && sink.light == 240 && sink.overlay == 3 && sink.normal == .7f,
                "Vertex wrapper changed transparency, geometry, UV, light, overlay or normal");
        require((sink.rgb & 255) > (sink.rgb >>> 16 & 255), "Metal chains remained neutral");
        new SpellManaVertexConsumer(sink, 0xff3000, false).setColor(245,245,245,37);
        require((sink.rgb >>> 16 & 255) > (sink.rgb & 255), "Second caster inherited first caster color");
        new SpellManaVertexConsumer(sink, cyan, true).setColor(180,180,180,19);
        require(sink.rgb == 0xb4b4b4 && sink.alpha == 19, "Texture tint applied twice to neutral lighting");
        new SpellManaVertexConsumer(sink, 0x141416, false).setColor(180,180,180,37).setUv2(240,241);
        require(maxRgb(sink.rgb) > 0 && maxRgb(sink.rgb) < 90 && sink.alpha == 37 && sink.light == 240,
                "Charcoal chains lost darkness, visibility, alpha or native light");
        new SpellManaVertexConsumer(sink, 0x141416, true).setColor(180,180,180,19);
        require(sink.rgb == 0xb4b4b4 && sink.alpha == 19, "Charcoal texture was darkened twice by neutral lighting");
        new SpellManaVertexConsumer(sink, 0x141416, true).setColor(180,80,40,19);
        require(sink.rgb == 0xb4b4b4 && sink.alpha == 19, "Charcoal texture was darkened twice by colored lighting");
        VertexConsumer atlasToSprite = new SpellManaVertexConsumer(sink, cyan, true,.2f,.45f,.4f,.65f);
        atlasToSprite.setUv(.2f,.45f);
        require(sink.u == 0 && sink.v == 0, "Sprite first UV no longer maps to original first texel");
        atlasToSprite.setUv(.4f,.65f);
        require(Math.abs(sink.u-1)<.00001f && Math.abs(sink.v-1)<.00001f,"Sprite last UV no longer maps to original last texel");
        if(args.length>0) verifyNativeChainTexture(Path.of(args[0]));
        ManaCastColor first = new ManaCastColor(UUID.randomUUID(), cyan);
        ManaCastColor second = new ManaCastColor(UUID.randomUUID(), 0xff3000);
        require(SpellManaColorContext.current().isEmpty(), "Context started dirty");
        try (var ignored = SpellManaColorContext.push(first)) {
            require(SpellManaColorContext.current().orElseThrow().equals(first), "First caster missing");
            try (var nested = SpellManaColorContext.push(second)) {
                require(SpellManaColorContext.current().orElseThrow().equals(second), "Nested caster not isolated");
            }
            require(SpellManaColorContext.current().orElseThrow().equals(first), "Previous caster not restored");
        }
        require(SpellManaColorContext.current().isEmpty(), "Context leaked outside spell rendering");
        try {
            try (var ignored = SpellManaColorContext.push(first)) { throw new IllegalStateException("Expected"); }
        } catch (IllegalStateException expected) { }
        require(SpellManaColorContext.current().isEmpty(), "Context leaked after renderer failure");
        System.out.println("Spell mana render acceptance passed: " + detailPixels + " texture samples, vertex metadata and owner isolation.");
    }
    private static void verifyNativeChainTexture(Path png) throws Exception {
        var image = ImageIO.read(png.toFile());
        int[] colors = {0x32aaff,0x39e68b,0xf56cdb};
        for(int color:colors) {
            java.util.Set<Integer> values=new java.util.HashSet<>();
            int visible=0;
            for(int y=0;y<image.getHeight();y++) for(int x=0;x<image.getWidth();x++) {
                int nativeArgb=image.getRGB(x,y);
                int nativeAbgr=nativeArgb&0xff00ff00 | (nativeArgb&255)<<16 | nativeArgb>>>16&255;
                int output=SpellManaPalette.recolorAbgr(nativeAbgr,color);
                require(output>>>24==nativeAbgr>>>24,"Native chain silhouette/alpha changed");
                if((nativeAbgr>>>24)!=0) {
                    require(maxRgb(output)==maxRgb(nativeAbgr),"Native metal lighting levels lost");
                    visible++; values.add(maxRgb(output));
                }
            }
            require(visible==56 && values.size()==3,"Native chain texture shape/details fixture changed");
        }
        System.out.println("Native chain texture passed: original 56 visible texels, exact alpha, all 3 metal shade levels retained for blue/green/pink.");
    }
    private static int maxRgb(int value) { return Math.max(value & 255, Math.max(value >>> 8 & 255, value >>> 16 & 255)); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static final class Recording implements VertexConsumer {
        int rgb, alpha, light, overlay; float x,u,v,normal;
        public VertexConsumer addVertex(float x,float y,float z) { this.x=x; return this; }
        public VertexConsumer setColor(int r,int g,int b,int a) {rgb=r<<16|g<<8|b;alpha=a;return this;}
        public VertexConsumer setUv(float u,float v) {this.u=u;this.v=v;return this;}
        public VertexConsumer setUv1(int u,int v) {overlay=u;return this;}
        public VertexConsumer setUv2(int u,int v) {light=u;return this;}
        public VertexConsumer setNormal(float x,float y,float z) {normal=z;return this;}
    }
}
