package dev.arcanum.irons.client.manafamiliar;

/** Exercises the display lighting independently of Minecraft and saved mana ownership. */
public final class ManaFamiliarColorAcceptance {
    public static void main(String[] args) {
        int checked = 0;
        for (int red = 0; red <= 255; red += 17) {
            for (int green = 0; green <= 255; green += 17) {
                for (int blue = 0; blue <= 255; blue += 17) {
                    int color = red << 16 | green << 8 | blue;
                    for (float age : new float[]{0, 20, 80, 160, Float.NaN}) {
                        int body = ManaFamiliarColor.body(color, age);
                        int highlight = ManaFamiliarColor.highlight(color, age);
                        int particle = ManaFamiliarColor.particle(color, age);
                        require((body & 0xFF000000) == 0 && (highlight & 0xFF000000) == 0,
                                "display colors remain RGB");
                        if (ManaFamiliarColor.charcoal(color)) {
                            require(maximum(body) <= 37 && minimum(body) >= 32,
                                    "black mana retains a dark charcoal body");
                            require(minimum(highlight) >= 188 && maximum(highlight) <= 201,
                                    "black wing veins stay neutral and visible");
                        } else {
                            require(maximum(body) >= 166 && maximum(particle) >= 199,
                                    "colored body and particles have a minimum visible brightness");
                            int sourceMaximum = maximum(color), bodyMaximum = maximum(body);
                            for (int shift : new int[]{0, 8, 16}) {
                                int component = color >> shift & 255, litComponent = body >> shift & 255;
                                require(Math.abs(litComponent * sourceMaximum - component * bodyMaximum)
                                                <= sourceMaximum + bodyMaximum,
                                        "body preserves the affinity hue within RGB rounding");
                            }
                        }
                        checked++;
                    }
                }
            }
        }
        require(ManaFamiliarColor.charcoal(0x141416), "Necromancy uses black treatment");
        require(!ManaFamiliarColor.charcoal(0x81384B), "crimson Fire stays colored");
        require((ManaFamiliarColor.body(0x81384B, 0) >> 16 & 255)
                        > (ManaFamiliarColor.body(0x81384B, 0) & 255),
                "crimson Fire retains its dominant red");
        require(ManaFamiliarColor.withAlpha(0xFF123456, 2) == 0xFF123456, "alpha clamps high");
        require(ManaFamiliarColor.withAlpha(0xFF123456, -2) == 0x00123456, "alpha clamps low");
        require(ManaFamiliarColor.withAlpha(0x123456, Float.NaN) == 0x00123456, "invalid alpha fades out");
        System.out.println("Mana familiar color acceptance passed: samples=" + checked);
    }

    private static int maximum(int rgb) { return Math.max(rgb >> 16 & 255, Math.max(rgb >> 8 & 255, rgb & 255)); }
    private static int minimum(int rgb) { return Math.min(rgb >> 16 & 255, Math.min(rgb >> 8 & 255, rgb & 255)); }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private ManaFamiliarColorAcceptance() {}
}
