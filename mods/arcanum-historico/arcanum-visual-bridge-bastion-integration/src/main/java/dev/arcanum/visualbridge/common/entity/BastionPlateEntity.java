package dev.arcanum.visualbridge.common.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Immovable, disposable collision volume. Dimensions and wear are authored by the server. */
public final class BastionPlateEntity extends Entity {
    public static final int WARNING = 0, GROWING = 1, HOLD = 2, CRUMBLE = 3;
    private static final EntityDataAccessor<Float> WIDTH = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HEIGHT = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> TARGET_HEIGHT = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HEALTH = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> MAX_HEALTH = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> PHASE = data(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> ACTION = data(EntityDataSerializers.LONG);
    private long expiresAt;
    private int crumbleTicks = 8;

    private static <T> EntityDataAccessor<T> data(net.minecraft.network.syncher.EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(BastionPlateEntity.class, serializer);
    }

    public BastionPlateEntity(EntityType<? extends BastionPlateEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(WIDTH, 1.1F); builder.define(HEIGHT, 0.05F); builder.define(TARGET_HEIGHT, 2.2F);
        builder.define(HEALTH, 1F); builder.define(MAX_HEALTH, 1F); builder.define(PHASE, WARNING);
        builder.define(ACTION, 0L);
    }

    public void configure(long actionId, float width, float height, float health, long expiresAt) {
        configure(actionId, width, height, health, expiresAt, 8);
    }

    public void configure(long actionId, float width, float height, float health, long expiresAt, int crumbleTicks) {
        entityData.set(ACTION, actionId); entityData.set(WIDTH, width); entityData.set(TARGET_HEIGHT, height);
        entityData.set(MAX_HEALTH, health); entityData.set(HEALTH, health);
        this.expiresAt = expiresAt;
        this.crumbleTicks = Math.max(1, crumbleTicks);
        refreshDimensions();
    }

    public void phase(int phase, float collisionHeight) {
        // Repeated controller updates must not restart an individual plate's removal timer.
        if (!level().isClientSide && phase == CRUMBLE && phase() != CRUMBLE)
            expiresAt = Math.min(expiresAt, level().getGameTime() + crumbleTicks);
        entityData.set(PHASE, phase);
        entityData.set(HEIGHT, Math.clamp(collisionHeight, 0.05F, targetHeight()));
        blocksBuilding = solid();
        refreshDimensions();
    }

    public float collisionWidth() { return entityData.get(WIDTH); }
    public float collisionHeight() { return entityData.get(HEIGHT); }
    public float targetHeight() { return entityData.get(TARGET_HEIGHT); }
    public float healthFraction() { return Math.clamp(entityData.get(HEALTH) / entityData.get(MAX_HEALTH), 0, 1); }
    public float health() { return entityData.get(HEALTH); }
    public int phase() { return entityData.get(PHASE); }
    public long actionId() { return entityData.get(ACTION); }
    public boolean solid() { return !isRemoved() && (phase() == GROWING || phase() == HOLD); }

    @Override public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(collisionWidth(), collisionHeight());
    }
    @Override public boolean fudgePositionAfterSizeChange(EntityDimensions previousDimensions) { return false; }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (data == WIDTH || data == HEIGHT || data == PHASE) {
            blocksBuilding = solid();
            refreshDimensions();
        }
    }
    @Override public boolean canBeCollidedWith() { return solid(); }
    @Override public boolean canCollideWith(Entity other) {
        // A growing plate may overlap its neighbours, but must detect foreign solid entities
        // even while its own warning footprint is not yet solid.
        return !(other instanceof BastionPlateEntity plate && plate.actionId() == actionId())
                && super.canCollideWith(other);
    }
    @Override public boolean isPickable() { return solid(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeHitByProjectile() { return solid(); }
    @Override public void push(double x, double y, double z) { }
    @Override public void push(Entity entity) { }
    @Override public void move(MoverType type, Vec3 displacement) { }
    @Override public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || !solid() || isInvulnerableTo(source) || !Float.isFinite(amount) || amount <= 0) return false;
        damagePlate(amount);
        return true;
    }
    public void damagePlate(float damage) {
        if (level().isClientSide || !solid() || !Float.isFinite(damage) || damage <= 0) return;
        float remaining = Math.max(0, health() - damage);
        entityData.set(HEALTH, remaining);
        if (remaining == 0) phase(CRUMBLE, collisionHeight());
    }
    @Override public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        // Redundant expiry protects against a lost controller reference. noSave means unloading never
        // leaves a barrier in a later session, and entities never create blocks or drops.
        if (!level().isClientSide && (expiresAt <= 0 || level().getGameTime() >= expiresAt)) discard();
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { expiresAt = 0; }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
}
