package dev.arcanum.irons.manacolor;

import java.awt.Color;
import java.util.Objects;
import java.util.UUID;

/** Hue-family remap; alpha stays exact and dark neutral mana retains charcoal shading and luminous highlights. */
public final class ManaChromaticPalette {
    private static final float MIN_SATURATION = 0.16f;
    private static final float MIN_VALUE = 10.0f / 255.0f;

    public static int[] recolorNativePixels(int[] sourcePixels, int manaRgb) {
        Objects.requireNonNull(sourcePixels, "sourcePixels");
        ManaColorCache.checkRgb(manaRgb);
        int[] result = sourcePixels.clone();
        float[] target = Color.RGBtoHSB((manaRgb >>> 16) & 255, (manaRgb >>> 8) & 255, manaRgb & 255, null);
        boolean darkNeutral = isDarkNeutral(manaRgb);

        for (int i = 0; i < sourcePixels.length; i++) {
            int pixel = sourcePixels[i];
            int alpha = pixel >>> 24;
            if (alpha == 0) continue;

            int red = pixel & 255;
            int green = (pixel >>> 8) & 255;
            int blue = (pixel >>> 16) & 255;
            float[] source = Color.RGBtoHSB(red, green, blue, null);
            if (source[1] < MIN_SATURATION || source[2] <= MIN_VALUE) continue;

            if (darkNeutral) {
                int rgb = recolorDarkNeutralRgb(red << 16 | green << 8 | blue, manaRgb);
                result[i] = alpha << 24 | (rgb & 255) << 16 | rgb & 0xff00 | rgb >>> 16 & 255;
                continue;
            }

            // Preserve small source-hue variations as highlights/shading within the mana family.
            float hueOffset = source[0] - 0.5f;
            hueOffset -= (float) Math.floor(hueOffset + 0.5f);
            float hue = target[0] + hueOffset * 0.10f;
            hue -= (float) Math.floor(hue);
            // A neutral target must not inherit the source's saturation (black has no hue).
            float saturation = target[1] < MIN_SATURATION ? target[1]
                    : Math.min(0.98f, Math.max(target[1] * 0.78f, source[1] * 0.74f + target[1] * 0.26f));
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

    /** Saturated dark colors retain their existing hue filter; only charcoal/black uses this material curve. */
    public static boolean isDarkNeutral(int manaRgb) {
        int red = manaRgb >>> 16 & 255, green = manaRgb >>> 8 & 255, blue = manaRgb & 255;
        int maximum = Math.max(red, Math.max(green, blue));
        int minimum = Math.min(red, Math.min(green, blue));
        return maximum <= 64 && (maximum - minimum) * 4 <= maximum;
    }

    /**
     * Black cannot preserve a white source's RGB value without becoming white itself. Keep its texture
     * contrast with charcoal midtones and pale highlights instead. Alpha and engine lighting are external
     * to this RGB-only operation. The particle shader uses the same curve on its original atlas.
     */
    public static int recolorDarkNeutralRgb(int sourceRgb, int manaRgb) {
        int red = sourceRgb >>> 16 & 255, green = sourceRgb >>> 8 & 255, blue = sourceRgb & 255;
        int value = Math.max(red, Math.max(green, blue));
        if (value <= 8) return sourceRgb & 0xffffff;
        int mr = manaRgb >>> 16 & 255, mg = manaRgb >>> 8 & 255, mb = manaRgb & 255;
        int mv = Math.max(mr, Math.max(mg, mb));
        float tr = mv == 0 ? 1 : (float) mr / mv;
        float tg = mv == 0 ? 1 : (float) mg / mv;
        float tb = mv == 0 ? 1 : (float) mb / mv;
        float r = .88f * tr + .12f * red / value;
        float g = .88f * tg + .12f * green / value;
        float b = .88f * tb + .12f * blue / value;
        float maximum = Math.max(r, Math.max(g, b));
        float luminance = (.2126f * red + .7152f * green + .0722f * blue) / 255f;
        float highlights = luminance * luminance;
        highlights *= highlights;
        float charcoalValue = value * (.18f + .42f * highlights);
        return Math.round(r / maximum * charcoalValue) << 16
                | Math.round(g / maximum * charcoalValue) << 8 | Math.round(b / maximum * charcoalValue);
    }

    private ManaChromaticPalette() {}
}
