package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** White puffs continuously advected through irregular rotation, sway and rising turbulence. */
public final class VortexCloudParticle extends TextureSheetParticle {
    private final int fieldId;
    private final double radialSeed, phaseSeed, rise, spin;
    private double fraction, angle;
    private final float baseSize;
    private VortexCloudParticle(ClientLevel level, double x, double y, double z,
                                int id, double fraction, double angle, SpriteSet sprites) {
        super(level, x, y, z);
        fieldId = id; this.fraction = fraction; this.angle = angle;
        radialSeed = 0.15 + Math.sqrt(random.nextDouble()) * 0.85;
        phaseSeed = random.nextDouble() * Math.PI * 2;
        // A stronger rise makes each individual puff visibly trace a helix
        // through the field instead of hovering as a stationary ring layer.
        rise = 0.0085 + random.nextDouble() * 0.001;
        spin = 0.112 + random.nextDouble() * 0.008;
        lifetime = 48 + random.nextInt(17); hasPhysics = false;
        if (TornadoVisuals.fire(id, level)) {
            // Keep the white cloud body, with only a warm smoke tint so Fire
            // reads as a layer in the same vortex rather than another spell.
            rCol = 1.0F; gCol = 0.91F; bCol = 0.84F;
        } else {
            rCol = 0.96F; gCol = 0.98F; bCol = 1;
        }
        baseSize = 0.13F + random.nextFloat() * 0.11F;
        pickSprite(sprites);
        updatePosition(); xo = this.x; yo = this.y; zo = this.z;
    }
    @Override public void tick() {
        xo = x; yo = y; zo = z;
        if (age++ >= lifetime) { remove(); return; }
        TornadoVisuals.State state = TornadoVisuals.state(fieldId, level);
        if (state == null) { alpha *= 0.75F; if (alpha < 0.02F) remove(); return; }
        double power = Math.sqrt(state.packet().power());
        fraction += rise * power;
        angle += spin * (0.8 + power * 0.2);
        if (fraction > 1.08) { remove(); return; }
        updatePosition();
        alpha = (float) (state.growth(level.getGameTime()) * state.fade(level.getGameTime())) * 0.25F
                * Math.min(1, age / 8F) * Math.min(1, (lifetime - age) / 18F)
                * (float) Mth.clamp((1.08 - fraction) / 0.16, 0, 1);
    }
    private void updatePosition() {
        TornadoVisuals.State state = TornadoVisuals.state(fieldId, level);
        if (state == null) return;
        double time = level.getGameTime();
        // The server's packet radius already contains the authoritative growth
        // curve. Applying the local startup ramp here delayed and squared growth.
        double r = state.packet().radius()
                * (0.68 + 0.25 * Math.pow(Math.max(0, fraction), 0.65)) * radialSeed;
        r *= 0.94 + 0.06 * Math.sin(angle * 3 + fraction * 19 - time * 0.07 + phaseSeed);
        double swayX = Math.sin(time * 0.045 + fraction * 4) * state.packet().radius() * 0.10 * fraction;
        double swayZ = Math.cos(time * 0.033 + fraction * 6) * state.packet().radius() * 0.07 * fraction;
        setPos(state.packet().x() + Math.cos(angle) * r + swayX,
                state.packet().y() + fraction * state.packet().height(), state.packet().z() + Math.sin(angle) * r + swayZ);
        quadSize = baseSize * (float) (0.75 + state.packet().radius() * 0.06) * (float) (0.8 + fraction * 0.35);
        oRoll = roll; roll = (float) (angle * 0.18 + phaseSeed);
    }
    @Override public void render(VertexConsumer vertices, Camera camera, float partialTick) {
        super.render(vertices, camera, partialTick);
        if (alpha > 0.02F && !removed) TornadoVisuals.particleRendered(fieldId);
    }
    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public Provider(SpriteSet sprites) { this.sprites = sprites; }
        @Override public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                                 double id, double fraction, double angle) {
            return new VortexCloudParticle(level, x, y, z, (int) id, fraction, angle, sprites);
        }
    }
}
