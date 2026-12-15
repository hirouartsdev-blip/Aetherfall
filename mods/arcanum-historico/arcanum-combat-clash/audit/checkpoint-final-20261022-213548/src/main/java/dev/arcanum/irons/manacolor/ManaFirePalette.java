package dev.arcanum.irons.manacolor;

import java.awt.Color;
import java.util.Objects;

/** Remaps the warm fire band, retaining alpha and shading; charcoal mana keeps the native pale fire highlights. */
public final class ManaFirePalette {
    private static final float MIN_SATURATION = 0.12f;
    private static final float MIN_VALUE = 12.0f / 255.0f;
    private static final float WARM_HUE_MAX = 0.18f;
    private static final float WARM_HUE_MIN = 0.92f;
    private static final float FIRE_HUE_ANCHOR = 0.055f;
    private static final float HUE_FAMILY_SCALE = 0.42f;

    /**
     * @param sourcePixels packed pixels returned by NativeImage.getPixelRGBA (0xAABBGGRR)
     * @param manaRgb       personal mana color in ordinary 0xRRGGBB notation
     * @return a new packed-pixel array; the source and its alpha channel are never modified
     */
    public static int[] recolorNativePixels(int[] sourcePixels, int manaRgb) {
        Objects.requireNonNull(sourcePixels, "sourcePixels");
        ManaColorCache.checkRgb(manaRgb);
        int[] result = sourcePixels.clone();

        float[] target = Color.RGBtoHSB((manaRgb >>> 16) & 0xFF, (manaRgb >>> 8) & 0xFF, manaRgb & 0xFF, null);
        boolean darkNeutral = ManaChromaticPalette.isDarkNeutral(manaRgb);
        for (int i = 0; i < sourcePixels.length; i++) {
            int pixel = sourcePixels[i];
            int alpha = pixel >>> 24;
            if (alpha == 0) continue;

            int red = pixel & 0xFF;
            int green = (pixel >>> 8) & 0xFF;
            int blue = (pixel >>> 16) & 0xFF;
            float[] source = Color.RGBtoHSB(red, green, blue, null);
            if (!isWarm(source[0]) || source[1] < MIN_SATURATION || source[2] <= MIN_VALUE) continue;

            if (darkNeutral) {
                int rgb = ManaChromaticPalette.recolorDarkNeutralRgb(red << 16 | green << 8 | blue, manaRgb);
                result[i] = alpha << 24 | (rgb & 255) << 16 | rgb & 0xff00 | rgb >>> 16 & 255;
                continue;
            }

            // Keep source hue offsets within the mana hue family. Dark crimson therefore
            // stays distinct from vivid red and orange rather than collapsing into a flat tint.
            float sourceHue = source[0] > 0.5f ? source[0] - 1.0f : source[0];
            float hue = wrap(target[0] + (sourceHue - FIRE_HUE_ANCHOR) * HUE_FAMILY_SCALE);
            // Retain texture saturation differences while lifting pale mana palettes enough
            // to read clearly. Per-pixel value remains exact, including dark stone veining.
            float saturation = target[1] < MIN_SATURATION ? target[1]
                    : Math.min(0.96f, Math.max(target[1] * 0.72f, source[1] * 0.72f + target[1] * 0.28f));
            int argb = Color.HSBtoRGB(hue, saturation, source[2]);
            int outRed = (argb >>> 16) & 0xFF;
            int outGreen = (argb >>> 8) & 0xFF;
            int outBlue = argb & 0xFF;
            result[i] = (alpha << 24) | (outBlue << 16) | (outGreen << 8) | outRed;
        }
        return result;
    }

    private static boolean isWarm(float hue) {
        return hue <= WARM_HUE_MAX || hue >= WARM_HUE_MIN;
    }

    private static float wrap(float hue) {
        return hue - (float) Math.floor(hue);
    }

    private ManaFirePalette() {}
}
