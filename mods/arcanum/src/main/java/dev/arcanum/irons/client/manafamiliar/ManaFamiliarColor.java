package dev.arcanum.irons.client.manafamiliar;

/** Display-only lighting: the familiar never changes its owner's stored mana color. */
final class ManaFamiliarColor {
    static boolean charcoal(int rgb) {
        int red = rgb >> 16 & 255, green = rgb >> 8 & 255, blue = rgb & 255;
        int maximum = Math.max(red, Math.max(green, blue));
        return maximum <= 48 && maximum - Math.min(red, Math.min(green, blue)) <= 8;
    }

    static int body(int rgb, float age) {
        float pulse = pulse(age);
        if (charcoal(rgb)) {
            int light = 32 + Math.round(pulse * 2);
            return pack(light, light, light + 3);
        }
        return brighten(rgb, 0.65F + pulse * 0.035F);
    }

    static int highlight(int rgb, float age) {
        if (charcoal(rgb)) {
            int light = 188 + Math.round(pulse(age) * 8);
            return pack(light, light, light + 5);
        }
        int color = brighten(rgb, 0.86F + pulse(age) * 0.04F);
        return pack(mixWhite(color >> 16 & 255), mixWhite(color >> 8 & 255), mixWhite(color & 255));
    }

    static int particle(int rgb, float age) {
        if (charcoal(rgb)) {
            int light = 136 + Math.round(pulse(age) * 18);
            return pack(light, light, light + 5);
        }
        return brighten(rgb, 0.78F + pulse(age) * 0.04F);
    }

    static int withAlpha(int rgb, float alpha) {
        int opacity = Float.isFinite(alpha) ? Math.clamp(Math.round(alpha * 255), 0, 255) : 0;
        return opacity << 24 | rgb & 0xFFFFFF;
    }

    private static int brighten(int rgb, float minimumBrightness) {
        int red = rgb >> 16 & 255, green = rgb >> 8 & 255, blue = rgb & 255;
        int maximum = Math.max(red, Math.max(green, blue));
        float factor = Math.max(1, minimumBrightness * 255 / maximum);
        return pack(Math.round(red * factor), Math.round(green * factor), Math.round(blue * factor));
    }

    private static int mixWhite(int component) { return Math.round(component * 0.78F + 255 * 0.22F); }
    private static float pulse(float age) {
        return Float.isFinite(age) ? (float) (0.5 + 0.5 * Math.sin(age * 0.055)) : 0.5F;
    }
    private static int pack(int red, int green, int blue) {
        return Math.clamp(red, 0, 255) << 16 | Math.clamp(green, 0, 255) << 8 | Math.clamp(blue, 0, 255);
    }

    private ManaFamiliarColor() {}
}
