package dev.arcanum.irons.manacolor;

import java.awt.Color;
import java.util.Objects;
import java.util.UUID;

/** General hue-family remap for future existing spell textures; alpha and pixel value stay exact. */
public final class ManaChromaticPalette {
    private static final float MIN_SATURATION = 0.16f;
    private static final float MIN_VALUE = 10.0f / 255.0f;

    public static int[] recolorNativePixels(int[] sourcePixels, int manaRgb) {
        Objects.requireNonNull(sourcePixels, "sourcePixels");
        ManaColorCache.checkRgb(manaRgb);
        int[] result = sourcePixels.clone();
        float[] target = Color.RGBtoHSB((manaRgb >>> 16) & 255, (manaRgb >>> 8) & 255, manaRgb & 255, null);

        for (int i = 0; i < sourcePixels.length; i++) {
            int pixel = sourcePixels[i];
            int alpha = pixel >>> 24;
            if (alpha == 0) continue;

            int red = pixel & 255;
            int green = (pixel >>> 8) & 255;
            int blue = (pixel >>> 16) & 255;
            float[] source = Color.RGBtoHSB(red, green, blue, null);
            if (source[1] < MIN_SATURATION || source[2] <= MIN_VALUE) continue;

            // Preserve small source-hue variations as highlights/shading within the mana family.
            float hueOffset = source[0] - 0.5f;
            hueOffset -= (float) Math.floor(hueOffset + 0.5f);
            float hue = target[0] + hueOffset * 0.10f;
            hue -= (float) Math.floor(hue);
            float saturation = Math.min(0.98f, Math.max(target[1] * 0.78f, source[1] * 0.74f + target[1] * 0.26f));
            int argb = Color.HSBtoRGB(hue, saturation, source[2]);
            result[i] = (alpha << 24) | ((argb & 255) << 16) | (argb & 0x0000FF00) | ((argb >>> 16) & 255);
        }
        return result;
    }

    public static int[] recolorFrame(UUID effectOwner, ManaCastColor castColor, int[] nativePixels) {
        Objects.requireNonNull(nativePixels, "nativePixels");
        if (effectOwner == null || castColor == null || !castColor.casterId().equals(effectOwner)) {
            return nativePixels.clone();
        }
        return recolorNativePixels(nativePixels, castColor.rgb());
    }

    private ManaChromaticPalette() {}
}
