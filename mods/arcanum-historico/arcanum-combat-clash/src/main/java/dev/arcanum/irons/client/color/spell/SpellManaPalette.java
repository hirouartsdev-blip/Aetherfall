package dev.arcanum.irons.client.color.spell;

import dev.arcanum.irons.manacolor.ManaChromaticPalette;

/** General spell filter: exact alpha; native value is retained except for luminous charcoal mana. */
public final class SpellManaPalette {
    public static int recolorRgb(int sourceRgb, int manaRgb) {
        if (ManaChromaticPalette.isDarkNeutral(manaRgb))
            return ManaChromaticPalette.recolorDarkNeutralRgb(sourceRgb, manaRgb);
        int red = sourceRgb >>> 16 & 255, green = sourceRgb >>> 8 & 255, blue = sourceRgb & 255;
        int value = Math.max(red, Math.max(green, blue));
        if (value <= 8) return sourceRgb & 0xffffff;
        int mr = manaRgb >>> 16 & 255, mg = manaRgb >>> 8 & 255, mb = manaRgb & 255;
        int mv = Math.max(mr, Math.max(mg, mb));
        float tr = mv == 0 ? 1 : (float) mr / mv, tg = mv == 0 ? 1 : (float) mg / mv, tb = mv == 0 ? 1 : (float) mb / mv;
        // Same 72/28 filter as the generic particle shader: keep native color variation and brightness.
        float r = .72f * tr + .28f * red / value;
        float g = .72f * tg + .28f * green / value;
        float b = .72f * tb + .28f * blue / value;
        float maximum = Math.max(r, Math.max(g, b));
        return Math.round(r / maximum * value) << 16 | Math.round(g / maximum * value) << 8 | Math.round(b / maximum * value);
    }

    public static int recolorAbgr(int sourceAbgr, int manaRgb) {
        if ((sourceAbgr >>> 24) == 0) return sourceAbgr;
        int rgb = (sourceAbgr & 255) << 16 | sourceAbgr & 0xff00 | sourceAbgr >>> 16 & 255;
        int result = recolorRgb(rgb, manaRgb);
        return sourceAbgr & 0xff000000 | (result & 255) << 16 | result & 0xff00 | result >>> 16 & 255;
    }

    public static int recolorVertexRgb(int sourceRgb, int manaRgb, boolean textureRecolored) {
        int red = sourceRgb >>> 16 & 255, green = sourceRgb >>> 8 & 255, blue = sourceRgb & 255;
        // White/gray model lighting must not apply the mana hue a second time to a recolored texture.
        if (textureRecolored && Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue)) <= 8)
            return sourceRgb & 0xffffff;
        if (textureRecolored && ManaChromaticPalette.isDarkNeutral(manaRgb)) {
            // The charcoal curve already lives in the texture. Remove native colored lighting
            // without applying its darkening gain a second time to the same geometry.
            int value = Math.max(red, Math.max(green, blue));
            return value << 16 | value << 8 | value;
        }
        return recolorRgb(sourceRgb, manaRgb);
    }

    private SpellManaPalette() {}
}
