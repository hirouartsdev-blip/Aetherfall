package dev.arcanum.visualbridge.client;

import io.redspace.ironsspellbooks.particle.BlastwaveParticleOptions;
import io.redspace.ironsspellbooks.particle.SparkParticleOptions;
import io.redspace.ironsspellbooks.particle.FogParticleOptions;
import io.redspace.ironsspellbooks.particle.FallingBlockParticleOption;
import io.redspace.ironsspellbooks.particle.ShockwaveParticleOptions;
import io.redspace.ironsspellbooks.registries.ParticleRegistry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Uses Iron's registered particle providers and their runtime resources.
 * No texture, particle definition, model or animation is bundled by the bridge.
 */
public final class IronVisualResources {
    private IronVisualResources() {
    }

    public static ParticleOptions fire() {
        return ParticleRegistry.DRAGON_FIRE_PARTICLE.get();
    }

    public static ParticleOptions fierySmoke() {
        return ParticleRegistry.FIERY_SMOKE_PARTICLE.get();
    }

    public static ParticleOptions embers() {
        return ParticleRegistry.EMBER_PARTICLE.get();
    }

    public static ParticleOptions sparks() {
        return new SparkParticleOptions(1.0f, 0.6f, 0.3f);
    }

    public static ParticleOptions blastwave(float radius) {
        return new BlastwaveParticleOptions(1.0f, 0.6f, 0.3f, radius);
    }

    public static ParticleOptions snow() { return ParticleRegistry.SNOWFLAKE_PARTICLE.get(); }
    public static ParticleOptions snowDust() { return ParticleRegistry.SNOW_DUST.get(); }
    public static ParticleOptions pollen() { return ParticleRegistry.FIREFLY_PARTICLE.get(); }
    public static ParticleOptions cleanse() { return ParticleRegistry.CLEANSE_PARTICLE.get(); }
    public static ParticleOptions ender() { return ParticleRegistry.UNSTABLE_ENDER_PARTICLE.get(); }
    public static ParticleOptions lightning() { return ParticleRegistry.ELECTRICITY_PARTICLE.get(); }
    public static ParticleOptions blood() { return ParticleRegistry.BLOOD_PARTICLE.get(); }
    public static ParticleOptions bloodGround() { return ParticleRegistry.BLOOD_GROUND_PARTICLE.get(); }
    public static ParticleOptions wisp() { return ParticleRegistry.WISP_PARTICLE.get(); }
    public static ParticleOptions acid() { return ParticleRegistry.ACID_PARTICLE.get(); }
    public static ParticleOptions acidBubble() { return ParticleRegistry.ACID_BUBBLE_PARTICLE.get(); }
    public static ParticleOptions arcane() { return ParticleRegistry.SIPHON_PARTICLE.get(); }
    public static ParticleOptions portalFrame() { return ParticleRegistry.PORTAL_FRAME_PARTICLE.get(); }
    public static ParticleOptions temporalMote() {
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("chronomancy", "temporal_mote");
        var particle = net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE.getOptional(id).orElse(null);
        return particle instanceof net.minecraft.core.particles.SimpleParticleType simple ? simple : sparks(.82f, .7f, 1);
    }
    public static ParticleOptions sparks(float r, float g, float b) { return new SparkParticleOptions(r, g, b); }
    public static ParticleOptions fog(float r, float g, float b, float scale) { return new FogParticleOptions(r, g, b, scale); }
    public static ParticleOptions blastwave(float r, float g, float b, float radius) { return new BlastwaveParticleOptions(r, g, b, radius); }
    public static ParticleOptions fallingBlock(BlockState state, Vec3 motion) {
        return new FallingBlockParticleOption(state, motion);
    }
    public static ParticleOptions shockwave(float r, float g, float b, float radius) {
        return new ShockwaveParticleOptions(new org.joml.Vector3f(r, g, b), radius, true);
    }
}
