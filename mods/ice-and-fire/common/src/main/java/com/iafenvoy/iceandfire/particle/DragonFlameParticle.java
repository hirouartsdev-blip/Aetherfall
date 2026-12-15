package com.iafenvoy.iceandfire.particle;

import com.iafenvoy.iceandfire.entity.FireDragonEntity;
import com.iafenvoy.iceandfire.render.entity.feature.FireDragonMouthFeatureRenderer;
import com.iafenvoy.uranus.object.VecUtil;
import com.iafenvoy.uranus.util.RandomHelper;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.NotNull;

public class DragonFlameParticle extends SpriteBillboardParticle {
    private final Vec3d mouth;
    private final float maxTravelDistance;
    private final float outerScale;
    private final boolean hotCore;
    private final int dragonId;
    private Vec3d anchorUpperLip, anchorLowerLip;
    private float anchorJawAngle;

    protected DragonFlameParticle(DragonFlameParticleType parameters, ClientWorld world, double x, double y, double z, double velocityX, double velocityY, double velocityZ, SpriteProvider spriteProvider) {
        super(world, x, y, z);
        this.mouth = new Vec3d(x, y, z);
        this.dragonId = parameters.getDragonId();
        this.maxTravelDistance = parameters.getMaxTravelDistance();
        this.hotCore = this.random.nextFloat() < 0.28F;
        this.outerScale = MathHelper.clamp(parameters.getScale() * 0.1F, 0.25F, 0.7F);
        float size = parameters.getScale();
        this.gravityStrength = 0.0F;
        this.collidesWithWorld = false;
        if (this.maxTravelDistance > 0) {
            Vec3d direction = new Vec3d(velocityX, velocityY, velocityZ).normalize();
            Vec3d sideways = direction.crossProduct(Math.abs(direction.y) < 0.95 ? new Vec3d(0, 1, 0) : new Vec3d(1, 0, 0)).normalize();
            Vec3d vertical = direction.crossProduct(sideways).normalize();
            double finalRadius = MathHelper.clamp(size * 0.2, 0.35, 1.4) * Math.min(1, this.maxTravelDistance / 24D);
            double radius = Math.sqrt(this.random.nextDouble()) * finalRadius * (this.hotCore ? 0.16 : 1);
            double angle = this.random.nextDouble() * Math.PI * 2;
            Vec3d rim = sideways.multiply(Math.cos(angle) * radius).add(vertical.multiply(Math.sin(angle) * radius));
            Vec3d travel = direction.multiply(this.maxTravelDistance).add(rim).normalize();
            double speed = 0.85 + this.random.nextDouble() * 0.3;
            this.setVelocity(travel.x * speed, travel.y * speed, travel.z * speed);
            this.velocityMultiplier = 1;
            this.maxAge = Math.min(155, (int) Math.ceil(this.maxTravelDistance / speed) + 2);
            this.scale = 0.08F;
        } else {
            // Fire-charge and death particles keep their original unbounded behavior.
            this.scale *= (float) RandomHelper.nextDouble(size, size * 2);
            this.maxAge = 30;
            this.setVelocity(RandomHelper.randomize(velocityX, 0.5), RandomHelper.randomize(velocityY, 0.5), RandomHelper.randomize(velocityZ, 0.5));
        }
        this.setSprite(spriteProvider);
    }

    public static ParticleFactory<DragonFlameParticleType> factory(SpriteProvider spriteProvider) {
        return (parameters, world, x, y, z, velocityX, velocityY, velocityZ) -> {
            if (parameters.getMaxTravelDistance() <= 0)
                return new DragonFlameParticle(parameters, world, x, y, z, velocityX, velocityY, velocityZ, spriteProvider);
            if (!(world.getEntityById(parameters.getDragonId()) instanceof FireDragonEntity dragon)) return null;
            var attachment = FireDragonMouthFeatureRenderer.attachmentFor(dragon);
            // Never display a continuous jet at the approximate server head origin.
            if (attachment == null) return null;
            Vec3d origin = attachment.mouth();
            Vec3d serverDirection = new Vec3d(velocityX, velocityY, velocityZ).normalize();
            Vec3d endpoint = new Vec3d(x, y, z).add(serverDirection.multiply(parameters.getMaxTravelDistance()));
            Vec3d direction = endpoint.subtract(origin);
            float distance = (float) Math.min(parameters.getMaxTravelDistance(), direction.length());
            if (distance < 0.05 || !Double.isFinite(direction.lengthSquared())) return null;
            DragonFlameParticleType anchored = new DragonFlameParticleType(parameters.getScale(), distance, parameters.getDragonId());
            DragonFlameParticle particle = new DragonFlameParticle(anchored, world, origin.x, origin.y, origin.z,
                    direction.x, direction.y, direction.z, spriteProvider);
            particle.anchorUpperLip = attachment.upperLip();
            particle.anchorLowerLip = attachment.lowerLip();
            particle.anchorJawAngle = attachment.jawAngle();
            return particle;
        };
    }

    @Override
    public int getBrightness(float partialTick) {
        return 240;
    }

    @SuppressWarnings("deprecation")
    @Override
    public void tick() {
        if (this.maxTravelDistance > 0) {
            Vec3d current = new Vec3d(this.x, this.y, this.z);
            Vec3d next = current.add(this.velocityX, this.velocityY, this.velocityZ);
            if (this.mouth.squaredDistanceTo(next) > this.maxTravelDistance * this.maxTravelDistance
                    || this.world.raycast(new RaycastContext(current, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, ShapeContext.absent())).getType() != HitResult.Type.MISS) {
                this.markDead();
                return;
            }
        }
        super.tick();
        if (this.maxTravelDistance > 0) {
            float progress = (float) Math.min(1, this.mouth.distanceTo(new Vec3d(this.x, this.y, this.z)) / this.maxTravelDistance);
            float flicker = 0.93F + 0.07F * MathHelper.sin(this.age * 1.7F);
            this.scale = (0.08F + this.outerScale * progress * (this.hotCore ? 0.48F : 1)) * flicker;
            if (this.hotCore) this.setColor(1, 0.97F - progress * 0.25F, 0.65F - progress * 0.5F);
            else if (progress < 0.78F) this.setColor(1, 0.82F - progress * 0.48F, 0.16F);
            else {
                // The same flame texture fades into a restrained smoky outer edge.
                float smoke = (progress - 0.78F) / 0.22F;
                this.setColor(1 - smoke * 0.78F, 0.44F - smoke * 0.25F, 0.16F);
                this.alpha = 1 - smoke * 0.75F;
            }
        }
        BlockState state = this.world.getBlockState(VecUtil.createBlockPos(this.x, this.y, this.z));
        if (state != null && state.isSolid())
            this.markDead();
    }

    @Override
    public @NotNull ParticleTextureSheet getType() {
        return ParticleTextureSheet.PARTICLE_SHEET_LIT;
    }
}
