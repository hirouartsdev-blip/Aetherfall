package dev.arcanum.irons.client.color;

import dev.arcanum.irons.manacolor.ManaChromaticPalette;
import io.redspace.ironsspellbooks.particle.BlastwaveParticleOptions;
import io.redspace.ironsspellbooks.particle.SparkParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import org.joml.Vector3f;

/** Only these two native magical materials expose tint; block debris and other options pass through. */
public final class ManaFireballParticleOptions {
    public static ParticleOptions withColor(ParticleOptions original, int rgb) {
        if (rgb < 0 || rgb > 0xFFFFFF) return original;
        if (!(original instanceof SparkParticleOptions) && !(original instanceof BlastwaveParticleOptions)) return original;
        Vector3f tint = new Vector3f((rgb >>> 16 & 255) / 255f, (rgb >>> 8 & 255) / 255f, (rgb & 255) / 255f);
        if (ManaChromaticPalette.isDarkNeutral(rgb)) {
            // Fireball particles have their own atlas pipeline; avoid multiplying sparks by literal zero.
            Vector3f nativeTint = original instanceof BlastwaveParticleOptions wave ? wave.getColor()
                    : ((SparkParticleOptions) original).color;
            int nativeRgb = channel(nativeTint.x) << 16 | channel(nativeTint.y) << 8 | channel(nativeTint.z);
            int charcoal = ManaChromaticPalette.recolorDarkNeutralRgb(nativeRgb, rgb);
            tint.set((charcoal >>> 16 & 255) / 255f, (charcoal >>> 8 & 255) / 255f, (charcoal & 255) / 255f);
        }
        if (original instanceof BlastwaveParticleOptions wave) return new BlastwaveParticleOptions(tint, wave.getScale());
        return new SparkParticleOptions(tint);
    }
    private static int channel(float value) { return Math.round(Math.max(0, Math.min(1, value)) * 255); }
    private ManaFireballParticleOptions() {}
}
