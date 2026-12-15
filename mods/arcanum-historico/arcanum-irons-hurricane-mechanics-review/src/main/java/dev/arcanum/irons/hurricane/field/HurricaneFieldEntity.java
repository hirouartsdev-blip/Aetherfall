package dev.arcanum.irons.hurricane.field;

import dev.arcanum.irons.hurricane.HurricaneRegistry;
import dev.arcanum.irons.hurricane.network.HurricaneNetwork;
import dev.arcanum.irons.hurricane.network.HurricaneTargetPayload;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.entity.mobs.AntiMagicSusceptible;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** One authoritative moving wind field; particles read its vanilla entity state. */
public final class HurricaneFieldEntity extends Projectile implements AntiMagicSusceptible {
    private static final EntityDataAccessor<Float> RADIUS = floatData();
    private static final EntityDataAccessor<Float> HEIGHT = floatData();
    private static final EntityDataAccessor<Float> POWER = floatData();
    private static final EntityDataAccessor<Integer> AGE = intData();
    private static final EntityDataAccessor<Integer> LIFETIME = intData();
    private static final EntityDataAccessor<Integer> GROWTH = intData();
    private static final EntityDataAccessor<Boolean> FIRE = SynchedEntityData.defineId(HurricaneFieldEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int MAX_TRACKED_TARGETS = 256;
    private UUID casterId;
    private double remainingDistance, speed;
    private Vec3 direction = Vec3.ZERO;
    private boolean configured, halted;
    private final Map<UUID, Long> firePulses = new HashMap<>();
    private final HurricaneCaptureState captures = new HurricaneCaptureState(MAX_TRACKED_TARGETS);
    private final Map<UUID, Entity> capturedNative = new HashMap<>();

    private static EntityDataAccessor<Float> floatData() {
        return SynchedEntityData.defineId(HurricaneFieldEntity.class, EntityDataSerializers.FLOAT);
    }
    private static EntityDataAccessor<Integer> intData() {
        return SynchedEntityData.defineId(HurricaneFieldEntity.class, EntityDataSerializers.INT);
    }
    public HurricaneFieldEntity(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(RADIUS, 3F);
        builder.define(HEIGHT, 10F);
        builder.define(POWER, 1F);
        builder.define(AGE, 0);
        builder.define(LIFETIME, 200);
        builder.define(GROWTH, 20);
        builder.define(FIRE, false);
    }

    public static boolean trySpawn(ServerLevel level, LivingEntity caster, double power,
                                   float size, float speedMultiplier, float range, boolean fire) {
        return trySpawnEntity(level, caster, power, size, speedMultiplier, range, fire) != null;
    }
    /** Returns the committed field so the server controller can identify its presentation state. */
    public static HurricaneFieldEntity trySpawnEntity(ServerLevel level, LivingEntity caster, double power,
                                                     float size, float speedMultiplier, float range, boolean fire) {
        if (!validCaster(level, caster) || !Double.isFinite(power) || power <= 0
                || !validMultiplier(size, 2) || !validMultiplier(speedMultiplier, 2) || !validMultiplier(range, 3)
                || !HurricaneFieldRuntime.canSpawn(level, caster)) return null;
        Vec3 origin = launchOrigin(level, caster).orElse(null);
        if (origin == null) return null;
        Vec3 horizontal = launchDirection(caster);
        if (horizontal == null) return null;
        HurricaneFieldEntity field = HurricaneRegistry.FIELD.get().create(level);
        if (field == null) return null;
        field.setOwner(caster);
        field.casterId = caster.getUUID();
        field.entityData.set(RADIUS, (float) Math.clamp(HurricaneFieldConfig.BASE_RADIUS.get() * size, 0.5, 24));
        field.entityData.set(HEIGHT, (float) Math.clamp(HurricaneFieldConfig.BASE_HEIGHT.get() * size, 1.5, 48));
        field.entityData.set(POWER, (float) Math.clamp(power, 0.25, 4));
        field.entityData.set(FIRE, fire);
        field.entityData.set(GROWTH, HurricaneFieldConfig.GROWTH_TICKS.get());
        field.remainingDistance = HurricaneFieldConfig.BASE_DISTANCE.get() * range;
        field.speed = HurricaneFieldConfig.TRAVEL_SPEED.get() * speedMultiplier;
        int travelTicks = (int) Math.ceil(field.remainingDistance / field.speed);
        field.entityData.set(LIFETIME, Math.max(HurricaneFieldConfig.BASE_DURATION.get(), travelTicks + 20));
        field.direction = horizontal;
        field.configured = true;
        field.setPos(origin);
        field.setDeltaMovement(horizontal.scale(field.speed));
        field.refreshDimensions();
        if (!level.addFreshEntity(field)) return null;
        HurricaneFieldRuntime.added(field);
        return field;
    }

    /** Native pre-cast guard; no field creation, world mutation, target selection or payment. */
    public static boolean canLaunch(ServerLevel level, LivingEntity caster) {
        return validCaster(level, caster) && HurricaneFieldRuntime.canSpawn(level, caster)
                && launchOrigin(level, caster).isPresent();
    }
    private static boolean validCaster(ServerLevel level, LivingEntity caster) {
        return level != null && caster != null && caster.level() == level && caster.isAlive()
                && !caster.isRemoved() && !caster.isSpectator();
    }
    private static Vec3 launchDirection(LivingEntity caster) {
        Vec3 aim = caster.getLookAngle();
        Vec3 horizontal = new Vec3(aim.x, 0, aim.z);
        if (!finite(horizontal)) return null;
        if (horizontal.lengthSqr() < 1.0e-8) horizontal = Vec3.directionFromRotation(0, caster.getYRot());
        return finite(horizontal) && horizontal.lengthSqr() > 0 ? horizontal.normalize() : null;
    }
    private static Optional<Vec3> launchOrigin(ServerLevel level, LivingEntity caster) {
        Vec3 horizontal = launchDirection(caster);
        if (horizontal == null) return Optional.empty();
        Vec3 casterBase = caster.position().add(0, 0.05, 0);
        Vec3 requested = casterBase.add(horizontal.scale(0.75));
        if (!validPoint(level, casterBase) || !validPoint(level, requested)
                || !loadedSegment(level, casterBase, requested)) return Optional.empty();
        // A vertical ground probe must not move a cast onto the roof of a wall.
        if (level.clip(new ClipContext(casterBase, requested, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, caster)).getType() != HitResult.Type.MISS) return Optional.empty();
        Vec3 top = requested.add(0, 2, 0), bottom = requested.add(0, -12, 0);
        if (!loadedSegment(level, top, bottom)) return Optional.empty();
        var ground = level.clip(new ClipContext(top, bottom, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        Vec3 origin = ground.getType() == HitResult.Type.BLOCK ? ground.getLocation().add(0, 0.05, 0) : requested;
        if (!validPoint(level, origin) || origin.y > casterBase.y + 0.001
                || !loadedSegment(level, casterBase, origin)
                || level.clip(new ClipContext(casterBase, origin, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, caster)).getType() != HitResult.Type.MISS) return Optional.empty();
        return Optional.of(origin);
    }
    private static boolean validMultiplier(float value, float max) { return Float.isFinite(value) && value >= 0.5F && value <= max; }
    public float getVisualRadius() { return entityData.get(RADIUS) * growth(); }
    public float getVisualHeight() { return entityData.get(HEIGHT) * growth(); }
    public boolean isFireHurricane() { return entityData.get(FIRE); }
    public double getPower() { return entityData.get(POWER); }
    public int getAgeTicks() { return entityData.get(AGE); }
    public int getLifetimeTicks() { return entityData.get(LIFETIME); }
    private float growth() { return 0.16F + 0.84F * Mth.clamp(getAgeTicks() / (float) entityData.get(GROWTH), 0, 1); }
    UUID casterId() { return casterId; }
    boolean ownerValid() {
        Entity owner = getOwner();
        return owner instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
                && !living.isSpectator() && living.level() == level();
    }
    boolean ignite() {
        if (level().isClientSide || isRemoved() || isFireHurricane() || !ownerValid()) return false;
        entityData.set(FIRE, true);
        return true;
    }
    @Override public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(Math.max(0.5F, getVisualRadius() * 2), Math.max(1, getVisualHeight()));
    }
    @Override public boolean fudgePositionAfterSizeChange(EntityDimensions previousDimensions) { return false; }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == RADIUS || key == HEIGHT || key == AGE || key == GROWTH) refreshDimensions();
    }
    @Override public boolean isPickable() { return true; }
    @Override public boolean canBeHitByProjectile() { return false; }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server) || isRemoved()) return;
        if (!configured || !ownerValid() || !validPoint(server, position())) { discard(); return; }
        int age = getAgeTicks() + 1;
        entityData.set(AGE, age);
        // Expiry stops this field's force; it never rewrites the target's existing momentum.
        if (age >= getLifetimeTicks()) { discard(); return; }
        moveField(server);
        if (isRemoved()) return;
        long now = server.getGameTime();
        captures.prune(now);
        for (UUID id : List.copyOf(capturedNative.keySet()))
            if (!captures.isCaptured(id)) stopPhysicalCapture(id);
        firePulses.values().removeIf(last -> now - last > 200);
        affectTargets(server, now);
        // No block placement: the removed Ars claim guard must not become unguarded fire griefing.
    }
    private void moveField(ServerLevel server) {
        if (halted || remainingDistance <= 0) { setDeltaMovement(Vec3.ZERO); return; }
        Vec3 motion = direction.scale(Math.min(speed, remainingDistance));
        Vec3 start = position(), end = start.add(motion);
        if (!validPoint(server, end) || !loadedSegment(server, start, end)) { discard(); return; }
        var hit = server.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 before = hit.getLocation().subtract(direction.scale(0.02));
            if (before.distanceToSqr(start) < start.distanceToSqr(end)) setPos(before);
            halted = true;
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        setPos(end);
        remainingDistance = Math.max(0, remainingDistance - motion.length());
        setDeltaMovement(remainingDistance > 0 ? motion : Vec3.ZERO);
    }
    private void affectTargets(ServerLevel server, long now) {
        double radius = getVisualRadius(), height = getVisualHeight();
        double capture = HurricaneFlow.captureRadius(radius, 0);
        // Observe current captures even when they have left broad phase, so a vacancy is released immediately.
        for (Entity target : List.copyOf(capturedNative.values())) {
            Vec3 point = target.getBoundingBox().getCenter();
            if (target.level() != server || !mayAffect(server, target) || !bodyLoaded(server, target)) {
                stopPhysicalCapture(target.getUUID());
            } else if (!insideRetention(point)) {
                stopNativeCapture(target.getUUID(), HurricaneTargetPayload.Phase.ESCAPED_EDGE);
            } else if (!visible(server, point) || !server.noBlockCollision(target, target.getBoundingBox())) {
                stopPhysicalCapture(target.getUUID());
            } else {
                tryCapturePhysical(target.getUUID(), now);
            }
        }
        AABB bounds = new AABB(getX() - capture, getY(), getZ() - capture,
                getX() + capture, getY() + height, getZ() + capture);
        // Retained bodies keep priority; vacancies use nearest distance with an entity-ID tie break.
        var candidates = server.getEntities(this, bounds, HurricaneFieldEntity::supportedTarget).stream()
                .sorted(Comparator.comparingInt((Entity target) -> captures.isCaptured(target.getUUID()) ? 0 : 1)
                        .thenComparingDouble(target -> target.getBoundingBox().getCenter().distanceToSqr(position()))
                        .thenComparingInt(Entity::getId))
                .limit(HurricaneFieldConfig.MAX_ENTITIES.get()).toList();
        HurricaneFlow.Parameters p = flowParameters();
        Vec3 drift = getDeltaMovement();
        for (Entity target : candidates) {
            if (!mayAffect(server, target) || !bodyLoaded(server, target)) continue;
            Vec3 point = target.getBoundingBox().getCenter();
            if (!visible(server, point)) continue;
            if (isFireHurricane() && target instanceof LivingEntity living) burn(living, point, now);
            if (captures.wasReleased(target.getUUID()) || !insideRetention(point)) continue;
            Vec3 velocity = target.getDeltaMovement();
            if (!finite(velocity)) continue;
            double gravity = target.isNoGravity() ? 0 : target instanceof LivingEntity living
                    ? living.getAttributeValue(Attributes.GRAVITY) : 0.04;
            double weight = effectiveWeight(target);
            if (!captures.isCaptured(target.getUUID()) && fitsFunnel(target)
                    && server.noBlockCollision(target, target.getBoundingBox())
                    && HurricaneFlow.canLift(p, weight, point.x - getX(), point.y - getY(), point.z - getZ(), gravity)
                    && tryCapturePhysical(target.getUUID(), now)) {
                capturedNative.put(target.getUUID(), target);
                HurricaneNetwork.target(this, target, HurricaneTargetPayload.Phase.CAPTURED);
            }
            boolean captured = captures.isCaptured(target.getUUID());
            if (captured && readyForSableRelease(target.getUUID(), point, now)) {
                capturedNative.remove(target.getUUID());
                throwOut(target, point, weight);
                HurricaneNetwork.target(this, target, HurricaneTargetPayload.Phase.RELEASED_TARGET);
                continue;
            }
            double phase = now * 0.045 + target.getId() * 0.73;
            var change = captured
                    ? HurricaneFlow.acceleration(p, weight, point.x - getX(), point.y - getY(), point.z - getZ(),
                            velocity.x, velocity.y, velocity.z, drift.x, drift.z, gravity, phase)
                    : HurricaneFlow.haloAcceleration(p, weight, point.x - getX(), point.y - getY(), point.z - getZ(),
                            velocity.x, velocity.z, drift.x, drift.z, phase);
            if (!Double.isFinite(change.x() + change.y() + change.z())
                    || change.x() * change.x() + change.y() * change.y() + change.z() * change.z() < 1.0e-10) continue;
            target.push(change.x(), change.y(), change.z());
            target.hasImpulse = true;
            target.hurtMarked = true;
        }
    }
    public HurricaneFlow.Parameters flowParameters() {
        return new HurricaneFlow.Parameters(getPower(), getVisualRadius(), getVisualHeight(), HurricaneFieldConfig.NATIVE_CAPACITY.get(),
                HurricaneFieldConfig.ATTRACTION.get(), HurricaneFieldConfig.ROTATION.get(),
                HurricaneFieldConfig.LIFT.get(), HurricaneFieldConfig.MAX_ACCELERATION.get());
    }
    private boolean bodyLoaded(ServerLevel server, Entity target) {
        AABB box = target.getBoundingBox();
        return finite(target.position()) && loadedSegment(server, new Vec3(box.minX, box.minY, box.minZ),
                new Vec3(box.maxX, box.maxY, box.maxZ));
    }
    private boolean fitsFunnel(Entity target) {
        AABB box = target.getBoundingBox();
        return HurricaneFlow.insideBody(box.minX - getX(), box.minY - getY(), box.minZ - getZ(),
                box.maxX - getX(), box.maxY - getY(), box.maxZ - getZ(), getVisualRadius(), getVisualHeight());
    }
    private boolean insideRetention(Vec3 point) {
        double height = getVisualHeight();
        return finite(point) && point.y >= getY() - 0.15 && point.y <= getY() + height + 1
                && Math.hypot(point.x - getX(), point.z - getZ())
                < HurricaneFlow.captureRadius(getVisualRadius(), (point.y - getY()) / height);
    }

    /** Optional adapters validate geometry/mass before claiming this shared, stable retention slot. */
    public boolean tryCapturePhysical(UUID id, long now) {
        return !level().isClientSide && !isRemoved() && captures.touch(id, now, HurricaneFieldConfig.MAX_CAPTURED.get());
    }
    public boolean isPhysicalCaptured(UUID id) { return captures.isCaptured(id); }
    public boolean wasPhysicalReleased(UUID id) { return captures.wasReleased(id); }
    public int getCapturedCount() { return captures.capturedCount(); }
    public void stopPhysicalCapture(UUID id) { stopNativeCapture(id, HurricaneTargetPayload.Phase.STOPPED_CAPTURE); }
    private void stopNativeCapture(UUID id, HurricaneTargetPayload.Phase phase) {
        captures.stop(id);
        Entity target = capturedNative.remove(id);
        if (target != null && !level().isClientSide && !isRemoved()) HurricaneNetwork.target(this, target, phase);
    }
    /** Late trackers receive the current native capture state without replaying old releases. */
    public void syncCaptures(ServerPlayer viewer) {
        if (level().isClientSide || isRemoved() || viewer.level() != level()) return;
        for (Entity target : List.copyOf(capturedNative.values())) {
            if (captures.isCaptured(target.getUUID()) && target.level() == level() && target.isAlive() && !target.isRemoved())
                HurricaneNetwork.targetToPlayer(this, target, HurricaneTargetPayload.Phase.CAPTURED, viewer);
        }
    }
    private static boolean supportedTarget(Entity target) {
        return target instanceof LivingEntity || target instanceof ItemEntity || target instanceof FallingBlockEntity;
    }
    private boolean mayAffect(ServerLevel server, Entity target) {
        Entity owner = getOwner();
        if (owner == null || target == owner || !target.isAlive() || target.isRemoved() || target.isSpectator()
                || target.isPassenger() || target instanceof ServerPlayer player && player.isCreative()
                || owner.isAlliedTo(target) || target.isAlliedTo(owner)
                || DamageSources.isFriendlyFireBetween(owner, target)) return false;
        // Tamed pets are protected independently of the team's friendly-fire switch.
        if (target instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) return false;
        return !(owner instanceof ServerPlayer && target instanceof ServerPlayer && !server.getServer().isPvpAllowed());
    }
    private void burn(LivingEntity target, Vec3 point, long now) {
        if (target.fireImmune() || !HurricaneFlow.insideFireColumn(point.x - getX(), point.y - getY(),
                point.z - getZ(), getVisualRadius(), getVisualHeight())) return;
        Long last = firePulses.get(target.getUUID());
        if (last != null && now - last < HurricaneFieldConfig.FIRE_PULSE_INTERVAL.get()) return;
        if (last == null && firePulses.size() >= MAX_TRACKED_TARGETS) return;
        firePulses.put(target.getUUID(), now);
        target.setRemainingFireTicks(Math.max(target.getRemainingFireTicks(), HurricaneFieldConfig.FIRE_DURATION.get()));
    }
    /** Top dwell shared with an optional body's world-space center of mass. Call after touching its slot this tick. */
    public boolean readyForSableRelease(UUID id, Vec3 point, long now) {
        if (level().isClientSide || isRemoved() || !finite(point)) return false;
        double radial = Math.hypot(point.x - getX(), point.z - getZ());
        boolean top = point.y >= getY() + getVisualHeight() * HurricaneFieldConfig.TOP_RELEASE_HEIGHT.get()
                && point.y <= getY() + getVisualHeight() + 1 && radial <= getVisualRadius();
        return captures.top(id, top, now, HurricaneFieldConfig.TOP_DWELL.get());
    }
    private void throwOut(Entity target, Vec3 point, double weight) {
        var impulse = HurricaneFlow.releaseImpulse(flowParameters(), weight,
                point.x - getX(), point.z - getZ(), target.getId() * 0.73);
        // Bound only our release impulse. A pre-existing dash or fall retains its momentum.
        target.push(impulse.x(), impulse.y(), impulse.z());
        target.hasImpulse = true;
        target.hurtMarked = true;
    }
    boolean visible(ServerLevel server, Vec3 point) {
        Vec3 base = position().add(0, 0.01, 0);
        Vec3 axis = new Vec3(getX(), point.y, getZ());
        // Air must reach the target's height before circulating sideways.
        // A horizontal-only ray would affect another room above a solid ceiling.
        return loadedSegment(server, base, axis) && loadedSegment(server, axis, point)
                && server.clip(new ClipContext(base, axis, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS
                && server.clip(new ClipContext(axis, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }
    private static double effectiveWeight(Entity target) {
        if (target instanceof ItemEntity item) {
            double unit = item.getItem().getItem() instanceof BlockItem block ? blockWeight(block.getBlock()) : 0.08;
            return Math.max(0.15, unit * item.getItem().getCount());
        }
        if (target instanceof FallingBlockEntity falling) return blockWeight(falling.getBlockState().getBlock());
        AABB box = target.getBoundingBox();
        double volume = box.getXsize() * box.getYsize() * box.getZsize() / 0.648;
        double resistance = target instanceof LivingEntity living ? living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
        return Math.clamp(volume * (1 + 3 * resistance), 0.15, 10000);
    }
    private static double blockWeight(Block block) {
        if (block == Blocks.IRON_BLOCK || block == Blocks.GOLD_BLOCK || block == Blocks.NETHERITE_BLOCK || block == Blocks.ANVIL) return 4;
        if (block == Blocks.OBSIDIAN || block == Blocks.CRYING_OBSIDIAN) return 3;
        if (block.defaultBlockState().is(BlockTags.PLANKS) || block.defaultBlockState().is(BlockTags.LOGS)) return 0.4;
        return 1.2;
    }
    static boolean loadedSegment(ServerLevel level, Vec3 start, Vec3 end) {
        if (!finite(start) || !finite(end)) return false;
        int minX = Mth.floor(Math.min(start.x, end.x)) >> 4, maxX = Mth.floor(Math.max(start.x, end.x)) >> 4;
        int minZ = Mth.floor(Math.min(start.z, end.z)) >> 4, maxZ = Mth.floor(Math.max(start.z, end.z)) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) if (!level.hasChunk(x, z)) return false;
        return true;
    }
    private static boolean validPoint(ServerLevel level, Vec3 point) {
        return finite(point) && point.y >= level.getMinBuildHeight() && point.y < level.getMaxBuildHeight()
                && Math.abs(point.x) <= 29_999_984 && Math.abs(point.z) <= 29_999_984
                && level.getWorldBorder().isWithinBounds(BlockPos.containing(point))
                && level.hasChunkAt(BlockPos.containing(point));
    }
    static boolean finite(Vec3 value) { return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z); }
    @Override public void onAntiMagic(MagicData magicData) { if (!level().isClientSide) discard(); }
    @Override public boolean isOnFire() { return false; }
    @Override public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!level().isClientSide) {
            HurricaneFieldRuntime.removed(this);
            HurricanePhysics.stop(getUUID());
            capturedNative.clear();
        }
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { configured = false; }
}
