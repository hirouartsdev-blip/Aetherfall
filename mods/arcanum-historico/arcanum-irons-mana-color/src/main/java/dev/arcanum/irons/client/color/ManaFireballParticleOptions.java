package dev.arcanum.irons.client.color;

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
        if (original instanceof BlastwaveParticleOptions wave) return new BlastwaveParticleOptions(tint, wave.getScale());
        return new SparkParticleOptions(tint);
    }
    private ManaFireballParticleOptions() {}
}
