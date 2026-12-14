package dev.arcanum.irons.spells;

import dev.arcanum.irons.manacolor.FireballManaColorEligibility;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import dev.arcanum.irons.manacolor.ManaFireballImpactPayload;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.entity.mobs.AntiMagicSusceptible;
import io.redspace.ironsspellbooks.network.particles.FieryExplosionParticlesPacket;
import io.redspace.ironsspellbooks.util.ParticleHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Arcanum owns motion and impact; Iron's supplies the fire art, damage pipeline and school. */
public final class ArcanumFireballEntity extends Projectile implements AntiMagicSusceptible, ManaCastColorCarrier {
    private static final EntityDataAccessor<Float> SIZE = data();
    private static final EntityDataAccessor<Float> SPEED = data();
    private static final EntityDataAccessor<Float> RANGE = data();
    private static final EntityDataAccessor<Optional<UUID>> COLOR_OWNER = SynchedEntityData.defineId(
            ArcanumFireballEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> COLOR_RGB = SynchedEntityData.defineId(
            ArcanumFireballEntity.class, EntityDataSerializers.INT);
    private float damage;
    private float explosionRadius;
    private double travelledDistance;
    private int lifetimeTicks;
    private boolean configured;

    private static EntityDataAccessor<Float> data() {
        return SynchedEntityData.defineId(ArcanumFireballEntity.class, EntityDataSerializers.FLOAT);
    }

    public ArcanumFireballEntity(EntityType<? extends ArcanumFireballEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SIZE, 1.0F);
        builder.define(SPEED, 1.0F);
        builder.define(RANGE, 1.0F);
        builder.define(COLOR_OWNER, Optional.empty());
        builder.define(COLOR_RGB, -1);
    }

    public void configure(LivingEntity owner, float size, float speedMultiplier,
                          float rangeMultiplier, float damage, float explosionRadius) {
        Objects.requireNonNull(owner, "owner");
        FireballMotion.positive("size multiplier", size);
        FireballMotion.positive("speed multiplier", speedMultiplier);
        FireballMotion.positive("range multiplier", rangeMultiplier);
        if (!Float.isFinite(damage) || damage < 0 || !Float.isFinite(explosionRadius) || explosionRadius < 0) {
            throw new IllegalArgumentException("Damage and impact radius must be finite and nonnegative");
        }
        lifetimeTicks = FireballMotion.lifetimeTicks(speedMultiplier, rangeMultiplier);
        setOwner(owner);
        // Capture on the server before spawn; clients receive this exact per-cast RGB through entity data.
        arcanum$setManaCastColor(null);
        if (level() instanceof ServerLevel && owner instanceof ServerPlayer player) {
            SpellCastColors.forServerCast(player, ArcanumSpellRegistry.FIREBALL_ID)
                    .ifPresent(this::arcanum$setManaCastColor);
        }
        entityData.set(SIZE, size);
        entityData.set(SPEED, speedMultiplier);
        entityData.set(RANGE, rangeMultiplier);
        this.damage = damage;
        this.explosionRadius = explosionRadius;
        travelledDistance = 0;
        configured = true;
        refreshDimensions();
    }

    @Override public Optional<ManaCastColor> arcanum$getManaCastColor() {
        int rgb = entityData.get(COLOR_RGB);
        if (rgb < 0 || rgb > 0xFFFFFF) return Optional.empty();
        return entityData.get(COLOR_OWNER).map(owner -> new ManaCastColor(owner, rgb));
    }

    @Override public void arcanum$setManaCastColor(ManaCastColor color) {
        entityData.set(COLOR_RGB, color == null ? -1 : color.rgb());
        entityData.set(COLOR_OWNER, color == null ? Optional.empty() : Optional.of(color.casterId()));
    }

    public float sizeMultiplier() { return entityData.get(SIZE); }
    public float speedMultiplier() { return entityData.get(SPEED); }
    public float rangeMultiplier() { return entityData.get(RANGE); }
    public float getSpeed() { return (float) FireballMotion.speed(speedMultiplier()); }
    public float getDamage() { return damage; }
    public float getExplosionRadius() { return explosionRadius; }
    public double travelledDistance() { return travelledDistance; }
    public double maximumRange() { return FireballMotion.range(rangeMultiplier()); }
    public double remainingRange() { return Math.max(0, maximumRange() - travelledDistance); }
    public int maximumLifetimeTicks() {
        return configured ? lifetimeTicks : FireballMotion.lifetimeTicks(speedMultiplier(), rangeMultiplier());
    }

    public void shoot(Vec3 direction) {
        if (!finite(direction) || !Double.isFinite(direction.lengthSqr()) || direction.lengthSqr() <= 0) {
            throw new IllegalArgumentException("Projectile direction must be finite and nonzero");
        }
        setDeltaMovement(direction.normalize().scale(FireballMotion.speed(speedMultiplier())));
        rotateWithMotion();
    }

    @Override public EntityDimensions getDimensions(Pose pose) {
        float size = sizeMultiplier();
        return EntityDimensions.scalable(size, size);
    }

    @Override public boolean fudgePositionAfterSizeChange(EntityDimensions previousDimensions) { return false; }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (accessor == SIZE) refreshDimensions();
    }

    @Override protected boolean canHitEntity(Entity target) {
        Entity owner = getOwner();
        return super.canHitEntity(target) && target != owner
                && (owner == null || !(owner.isAlliedTo(target) || target.isAlliedTo(owner)));
    }

    @Override public void tick() {
        super.tick();
        if (isRemoved()) return;
        if ((!level().isClientSide && !configured) || tickCount >= maximumLifetimeTicks()) {
            if (!level().isClientSide) discard();
            return;
        }
        Vec3 motion = getDeltaMovement();
        if (!finite(motion)) {
            if (!level().isClientSide) discard();
            return;
        }
        double remaining = remainingRange();
        if (remaining <= 0) {
            if (!level().isClientSide) discard();
            return;
        }
        double requestedDistance = motion.length();
        if (!Double.isFinite(requestedDistance)) {
            if (!level().isClientSide) discard();
            return;
        }
        double segmentDistance = FireballMotion.segmentDistance(requestedDistance, remaining);
        if (requestedDistance > segmentDistance) motion = motion.scale(segmentDistance / requestedDistance);
        setDeltaMovement(motion);

        Vec3 start = position(), end = start.add(motion);
        if (level() instanceof ServerLevel serverLevel) {
            // A sweep may cross a chunk border even when the starting chunk is still loaded.
            if (!loadedSegment(serverLevel, start, end)) { discard(); return; }
            HitResult hit = firstHit(start, end);
            if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
                if (isRemoved()) return;
                travelledDistance += start.distanceTo(hit.getLocation());
                setPos(hit.getLocation());
                onHit(hit);
                return;
            }
            // A different impact listener can consume or deflect the projectile.
            if (isRemoved()) return;
            if (!getDeltaMovement().equals(motion)) return;
        }
        setPos(end);
        travelledDistance += segmentDistance;
        rotateWithMotion();
        if (level().isClientSide) trailParticles(start, end);
        if (!level().isClientSide && segmentDistance >= remaining) discard();
    }

    private HitResult firstHit(Vec3 start, Vec3 end) {
        BlockHitResult block = level().clip(new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 entityEnd = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        float inflation = 0.3F * sizeMultiplier();
        AABB sweep = getBoundingBox().expandTowards(end.subtract(start)).inflate(inflation);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level(), this, start, entityEnd,
                sweep, this::canHitEntity, inflation);
        if (entity == null) return block;
        // This engine overload selects the nearest entity but reports its position rather than the
        // swept contact point. Recover the contact using the same inflated bounding box.
        Vec3 contact = entity.getEntity().getBoundingBox().inflate(inflation).clip(start, entityEnd).orElse(start);
        return new EntityHitResult(entity.getEntity(), contact);
    }

    @Override protected void onHit(HitResult hit) {
        if (!(level() instanceof ServerLevel serverLevel) || isRemoved() || hit.getType() == HitResult.Type.MISS) return;
        Vec3 contact = hit.getLocation();
        Vec3 backward = getDeltaMovement().normalize().scale(0.01);
        Vec3 sightOrigin = contact.subtract(backward);
        float radius = explosionRadius;
        List<Entity> targets = radius > 0
                ? serverLevel.getEntities(this, new AABB(contact, contact).inflate(radius))
                : hit instanceof EntityHitResult entityHit ? List.of(entityHit.getEntity()) : List.of();
        for (Entity target : targets) {
            if (!canHitEntity(target)) continue;
            double distanceSquared = target.distanceToSqr(contact);
            double radiusSquared = (double) radius * radius;
            if (radius > 0 && distanceSquared >= radiusSquared) continue;
            if (!Utils.hasLineOfSight(serverLevel, sightOrigin, target.getBoundingBox().getCenter(), true)) continue;
            float amount = radius > 0 ? (float) (damage * (1 - distanceSquared / radiusSquared)) : damage;
            if (amount > 0) DamageSources.applyDamage(target, amount,
                    ArcanumSpellRegistry.FIREBALL.get().getDamageSource(this, getOwner()));
        }
        // Only the native art packet is reused. No Explosion, fire placement or block changes occur.
        ManaCastColor color = FireballManaColorEligibility.snapshot(this).orElse(null);
        if (color == null) {
            PacketDistributor.sendToPlayersTrackingEntity(this, new FieryExplosionParticlesPacket(contact, radius));
        } else {
            PacketDistributor.sendToPlayersTrackingEntity(this, new ManaFireballImpactPayload(
                    level().dimension().location(), getUUID(), color, contact, radius));
        }
        serverLevel.playSound(null, contact.x, contact.y, contact.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.NEUTRAL, 4.0F, (1 + (random.nextFloat() - random.nextFloat()) * 0.2F) * 0.7F);
        discard();
    }

    private void trailParticles(Vec3 start, Vec3 end) {
        int count = Mth.clamp((int) (end.distanceToSqr(start) * 2), 1, 4);
        double spread = getBbHeight() * 0.2;
        ManaCastColor color = FireballManaColorEligibility.snapshot(this).orElse(null);
        for (int i = 0; i < count; i++) {
            Vec3 point = start.lerp(end, i / (double) count);
            double x = point.x + (random.nextDouble() - 0.5) * spread;
            double y = point.y + getBbHeight() * 0.5 + (random.nextDouble() - 0.5) * spread;
            double z = point.z + (random.nextDouble() - 0.5) * spread;
            if (color == null) {
                level().addParticle(ParticleHelper.FIERY_SMOKE, true, x, y, z, 0, 0, 0);
            } else {
                try (var ignored = ManaFireballTrailColorContext.push(color.rgb())) {
                    level().addParticle(ParticleHelper.FIERY_SMOKE, true, x, y, z, 0, 0, 0);
                }
            }
        }
    }

    private void rotateWithMotion() {
        Vec3 motion = getDeltaMovement();
        if (motion.lengthSqr() == 0) return;
        yRotO = getYRot();
        xRotO = getXRot();
        float yaw = (float) (Mth.atan2(motion.x, motion.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (Mth.atan2(motion.y, motion.horizontalDistance()) * Mth.RAD_TO_DEG);
        setYRot(yaw);
        setXRot(pitch);
        yRotO = yaw - Mth.wrapDegrees(yaw - yRotO);
        xRotO = pitch - Mth.wrapDegrees(pitch - xRotO);
    }

    private static boolean loadedSegment(ServerLevel level, Vec3 start, Vec3 end) {
        int minX = Mth.floor(Math.min(start.x, end.x)) >> 4;
        int maxX = Mth.floor(Math.max(start.x, end.x)) >> 4;
        int minZ = Mth.floor(Math.min(start.z, end.z)) >> 4;
        int maxZ = Mth.floor(Math.max(start.z, end.z)) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
            if (!level.hasChunk(x, z)) return false;
        return true;
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    @Override public void onAntiMagic(MagicData magicData) {
        if (!level().isClientSide) discard();
    }

    @Override public boolean isOnFire() { return false; }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        arcanum$getManaCastColor().ifPresent(color -> {
            CompoundTag snapshot = new CompoundTag();
            snapshot.putUUID("owner", color.casterId());
            snapshot.putInt("rgb", color.rgb());
            tag.put("ArcanumManaCastColor", snapshot);
        });
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        configured = false;
        arcanum$setManaCastColor(null);
        if (!tag.contains("ArcanumManaCastColor", Tag.TAG_COMPOUND)) return;
        CompoundTag snapshot = tag.getCompound("ArcanumManaCastColor");
        if (!snapshot.hasUUID("owner") || !snapshot.contains("rgb", Tag.TAG_INT)) return;
        try {
            arcanum$setManaCastColor(new ManaCastColor(snapshot.getUUID("owner"), snapshot.getInt("rgb")));
        } catch (IllegalArgumentException invalidSavedColor) {
            // An invalid legacy snapshot leaves the normal Iron fire art intact.
        }
    }
}
