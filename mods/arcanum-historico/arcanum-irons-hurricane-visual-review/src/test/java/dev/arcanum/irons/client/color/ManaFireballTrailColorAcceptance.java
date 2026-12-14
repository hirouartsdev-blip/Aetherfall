package dev.arcanum.irons.client.color;

/** Pixel checks for hue replacement, alpha preservation, and neutral highlights. */
public final class ManaFireballTrailColorAcceptance {
    public static void main(String[] args) {
        int orangePixel = rgba(255, 160, 12, 255);
        int blueRemapped = ManaFireballTrailParticleAtlasCache.remapPreservingLighting(orangePixel, 0x75B9FF);
        require(channel(blueRemapped, 16) > 0x50, "blue must add the missing blue channel instead of multiplying it to black");
        require(channel(blueRemapped, 24) == 255, "opaque sprite alpha must be preserved");

        int grayHighlight = rgba(242, 242, 242, 255);
        require(ManaFireballTrailParticleAtlasCache.remapPreservingLighting(grayHighlight, 0xFF7777) == grayHighlight,
                "neutral white highlights must remain white");
        int transparent = rgba(255, 160, 12, 0);
        require(ManaFireballTrailParticleAtlasCache.remapPreservingLighting(transparent, 0x80E8A0) == transparent,
                "transparent sprite pixels must remain transparent");
        System.out.println("Mana fireball trail color focused acceptance passed");
    }

    private static int rgba(int red, int green, int blue, int alpha) {
        return alpha << 24 | blue << 16 | green << 8 | red;
    }

    private static int channel(int pixel, int shift) { return pixel >>> shift & 255; }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private ManaFireballTrailColorAcceptance() {}
}
