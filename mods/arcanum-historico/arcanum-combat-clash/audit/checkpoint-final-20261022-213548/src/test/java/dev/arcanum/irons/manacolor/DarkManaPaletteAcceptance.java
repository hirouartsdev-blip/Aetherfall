package dev.arcanum.irons.manacolor;

import dev.arcanum.irons.client.color.spell.SpellManaPalette;
import java.util.Arrays;
import java.util.UUID;

/** Framework-free material checks for black necromancy, pale mana and unchanged colored palettes. */
public final class DarkManaPaletteAcceptance {
    public static void main(String[] args) {
        int charcoal = 0x141416;
        require(ManaChromaticPalette.isDarkNeutral(charcoal), "Necromancy charcoal was treated as a bright hue");
        require(ManaChromaticPalette.isDarkNeutral(0), "Pure black was rejected");
        require(!ManaChromaticPalette.isDarkNeutral(0x29133d), "Void purple was desaturated");
        require(!ManaChromaticPalette.isDarkNeutral(0x671f37), "Crimson was treated as charcoal");
        require(!ManaChromaticPalette.isDarkNeutral(0xd2d8df), "Pale wind was darkened");

        int checks = 0;
        for (int color : new int[]{0, charcoal, 0x242424}) {
            int previous = 0;
            for (int value = 16; value <= 255; value++) {
                int source = value << 16 | value << 8 | value;
                int result = SpellManaPalette.recolorRgb(source, color);
                require(max(result) > 0 && max(result) < value, "Dark mana disappeared or became white");
                require(max(result) >= previous, "Charcoal texture shading reversed");
                require(max(result) - min(result) <= 20, "Dark mana inherited a strong hue");
                previous = max(result);
                for (int alpha = 0; alpha <= 255; alpha++) {
                    int nativeAbgr = abgr(alpha, source);
                    int output = SpellManaPalette.recolorAbgr(nativeAbgr, color);
                    require(output >>> 24 == alpha, "Dark wind/chain transparency changed");
                    if (alpha == 0) require(output == nativeAbgr, "Hidden texels changed");
                    checks++;
                }
            }
            require(max(SpellManaPalette.recolorRgb(0xffffff, color)) >= 128, "Bright material highlights were lost");
            require(max(SpellManaPalette.recolorRgb(0x808080, color)) < 40, "Charcoal midtones became pale gray");
        }

        int[] fixture = {abgr(0, 0xff6000), abgr(37, 0xff6000), abgr(89, 0x804020),
                abgr(210, 0xffffff), abgr(255, 0x000408), abgr(71, 0x244466)};
        int[] original = fixture.clone();
        for (int color : new int[]{0, charcoal}) {
            int[] fire = ManaFirePalette.recolorNativePixels(fixture, color);
            int[] chromatic = ManaChromaticPalette.recolorNativePixels(fixture, color);
            require(Arrays.equals(fixture, original), "Shared source pixels were modified");
            for (int i = 0; i < fixture.length; i++) {
                require(fire[i] >>> 24 == fixture[i] >>> 24 && chromatic[i] >>> 24 == fixture[i] >>> 24,
                        "Atlas alpha changed");
            }
            require(max(fire[1]) > 0 && max(fire[1]) < 100, "Fire body lost its charcoal color");
            require(fire[3] == fixture[3] && fire[4] == fixture[4], "Native white glow or dark fire veining changed");
            require(fire[5] == fixture[5], "A non-fire hue changed in the fire atlas");
            UUID owner = UUID.randomUUID();
            require(Arrays.equals(fixture, ManaChromaticPalette.recolorFrame(UUID.randomUUID(),
                    new ManaCastColor(owner, color), fixture)), "A second owner inherited charcoal mana");
        }

        int neutral = ManaChromaticPalette.recolorNativePixels(new int[]{abgr(127, 0xff6000)}, 0xf0f0f0)[0];
        require(max(neutral) == min(neutral), "Neutral light mana inherited orange/red saturation");
        require(SpellManaPalette.recolorVertexRgb(0xb45028, charcoal, true) == 0xb4b4b4,
                "A recolored charcoal texture was darkened again by native colored vertices");
        for (int color : new int[]{0x32aaff, 0x39e68b, 0xf56cdb, 0x671f37, 0x29133d}) {
            for (int value = 9; value <= 255; value++) {
                int source = value << 16 | value / 2 << 8 | value / 4;
                int result = SpellManaPalette.recolorRgb(source, color);
                require(max(result) == value, "Existing colored spell brightness changed");
                checks++;
            }
            int[] fire = ManaFirePalette.recolorNativePixels(fixture, color);
            for (int i = 0; i < fire.length; i++) require(max(fire[i]) == max(fixture[i]), "Existing fire shading changed");
        }
        System.out.println("Dark mana palette acceptance passed: " + checks
                + " samples; charcoal gradients/highlights, exact alpha, immutable sources, owner isolation and colored brightness.");
    }

    private static int abgr(int alpha, int rgb) {
        return alpha << 24 | (rgb & 255) << 16 | rgb & 0xff00 | rgb >>> 16 & 255;
    }
    private static int max(int rgb) { return Math.max(rgb >>> 16 & 255, Math.max(rgb >>> 8 & 255, rgb & 255)); }
    private static int min(int rgb) { return Math.min(rgb >>> 16 & 255, Math.min(rgb >>> 8 & 255, rgb & 255)); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
