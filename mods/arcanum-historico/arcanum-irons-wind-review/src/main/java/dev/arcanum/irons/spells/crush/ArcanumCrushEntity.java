package dev.arcanum.irons.spells.crush;

import dev.arcanum.irons.spells.ArcanumSpellRegistry;
import io.redspace.ironsspellbooks.damage.DamageSources;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/** One marked target and one server-owned impact; the native LONG cast authorizes the fall. */
public final class ArcanumCrushEntity extends Entity {
    public static final int MARK = 0, FALL = 1, IMPACT = 2, MISS = 3, CANCEL = 4;
    private static final EntityDataAccessor<Integer> PHASE = data(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> PHASE_STARTED = data(EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> PHASE_TICKS = data(EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SIZE = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RADIUS = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> CONTACT_HEIGHT = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PREPARATION_PROGRESS = data(EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> LAUNCHED = data(EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> TARGET_ID = data(EntityDataSerializers.INT);

    private LivingEntity owner, target;
    private float damage;
    private int fallTicks = CrushRules.FALL_TICKS, resultTicks = CrushRules.RESULT_TICKS;
    private long preparationDeadline;
    private boolean configured, impactAttempted, attemptingImpact, damageConfirmed, impactSoundPlayed;

    private static <T> EntityDataAccessor<T> data(EntityDataSerializer<T> serializer) {
        return SynchedEntityData.defineId(ArcanumCrushEntity.class, serializer);
    }

    public ArcanumCrushEntity(EntityType<? extends ArcanumCrushEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PHASE, MARK);
        builder.define(PHASE_STARTED, 0L);
        builder.define(PHASE_TICKS, CrushRules.MARK_TICKS);
        builder.define(SIZE, 1.0F);
        builder.define(RADIUS, 0.85F);
        builder.define(CONTACT_HEIGHT, 1.8F);
        builder.define(PREPARATION_PROGRESS, 0.0F);
        builder.define(LAUNCHED, false);
        builder.define(TARGET_ID, -1);
    }

    public void configureMark(LivingEntity owner, LivingEntity target, float size, float markRadius,
                              float damage, int actualPreparationTicks, int fallTicks, int resultTicks) {
        if (level().isClientSide || configured || isRemoved()) {
            throw new IllegalStateException("A Crush mark is configured once on the server");
        }
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(target, "target");
        if (!Float.isFinite(size) || size <= 0 || !Float.isFinite(markRadius) || markRadius <= 0
                || !Float.isFinite(damage) || damage < 0 || actualPreparationTicks < 0
                || fallTicks < 1 || resultTicks < 1 || owner.level() != level() || target.level() != level()) {
            throw new IllegalArgumentException("Invalid Crush mark parameters");
        }
        Vec3 mark = new Vec3(target.getX(), target.getBoundingBox().minY, target.getZ());
        float height = target.getBbHeight();
        if (!finite(mark) || !Float.isFinite(height) || height <= 0) {
            throw new IllegalArgumentException("Invalid Crush target geometry");
        }
        this.owner = owner;
        this.target = target;
        this.damage = damage;
        this.fallTicks = fallTicks;
        this.resultTicks = resultTicks;
        entityData.set(SIZE, size);
        entityData.set(RADIUS, markRadius);
        entityData.set(CONTACT_HEIGHT, height);
        entityData.set(TARGET_ID, target.getId());
        setPos(mark);
        configured = true;
        setPhase(MARK, Math.max(1, actualPreparationTicks));
        // This watchdog only clears an abandoned preparation. It never launches a fall or adds
        // another charge period after the native LONG cast.
        preparationDeadline = level().getGameTime() + (long) actualPreparationTicks + fallTicks + resultTicks;
        refreshDimensions();
    }

    /** Read-only pre-debit check; a later commit still revalidates the same marked target. */
    public boolean canBeginFall() {
        return !level().isClientSide && configured && !isRemoved() && phase() == MARK && !wasLaunched()
                && participantsValid() && insideMark() && loadedGeometry() && clearDescent(0);
    }

    /** Called only when the same native paid cast commits successfully. */
    public boolean beginFall() {
        if (!canBeginFall()) {
            cancelPreparation();
            return false;
        }
        entityData.set(PREPARATION_PROGRESS, 1.0F);
        entityData.set(LAUNCHED, true);
        setPhase(FALL, fallTicks);
        return true;
    }

    /** Native cancellation/book changes before commit cannot create a damaging strike. */
    public void cancelPreparation() {
        if (!level().isClientSide && !isRemoved() && phase() == MARK && !wasLaunched()) {
            setPhase(CANCEL, resultTicks);
        }
    }

    public void setPreparationProgress(float progress) {
        if (!level().isClientSide && phase() == MARK && Float.isFinite(progress)) {
            entityData.set(PREPARATION_PROGRESS, Math.clamp(progress, 0, 1));
        }
    }

    public int phase() { return entityData.get(PHASE); }
    public long phaseStarted() { return entityData.get(PHASE_STARTED); }
    public int phaseTicks() { return entityData.get(PHASE_TICKS); }
    public Vec3 markCenter() { return position(); }
    public float targetContactHeight() { return entityData.get(CONTACT_HEIGHT); }
    public float sizeMultiplier() { return entityData.get(SIZE); }
    public float markRadius() { return entityData.get(RADIUS); }
    public float preparationProgress() { return entityData.get(PREPARATION_PROGRESS); }
    public int targetEntityId() { return entityData.get(TARGET_ID); }
    public boolean wasLaunched() { return entityData.get(LAUNCHED); }
    public boolean wasImpactConfirmed() { return phase() == IMPACT; }
    public float fallProgress(float partialTick) {
        return phase() == IMPACT ? 1 : CrushRules.fallProgress(
                level().getGameTime() + (double) partialTick - phaseStarted(), phaseTicks());
    }

    private void setPhase(int phase, int ticks) {
        entityData.set(PHASE, phase);
        entityData.set(PHASE_STARTED, level().getGameTime());
        entityData.set(PHASE_TICKS, Math.max(1, ticks));
    }

    /** Missing the mark is irreversible, but the already launched mass can finish its descent. */
    private void missDuringFall() {
        if (phase() == FALL) entityData.set(PHASE, MISS);
    }

    @Override public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide || isRemoved()) return;
        if (!configured || !loadedGeometry()) { discard(); return; }
        long now = level().getGameTime(), age = now - phaseStarted();
        if (age < 0) { discard(); return; }
        switch (phase()) {
            case MARK -> {
                if (!participantsValid() || !insideMark()) cancelPreparation();
                else if (now >= preparationDeadline) discard();
            }
            case FALL -> {
                if (!participantsValid() || !insideMark() || !clearDescent(fallProgress(0))) missDuringFall();
                if (age >= fallTicks) {
                    if (phase() == FALL) attemptImpact();
                    else discard();
                }
            }
            case MISS -> { if (age >= fallTicks) discard(); }
            case IMPACT, CANCEL -> { if (age >= phaseTicks()) discard(); }
            default -> discard();
        }
    }

    private boolean participantsValid() {
        return owner != null && target != null && owner != target
                && owner.isAlive() && !owner.isRemoved() && !owner.isSpectator() && owner.level() == level()
                && target.isAlive() && !target.isRemoved() && !target.isSpectator() && target.level() == level()
                && !owner.isAlliedTo(target) && !target.isAlliedTo(owner);
    }

    private boolean insideMark() {
        Vec3 mark = markCenter();
        return target != null && CrushRules.insideMark(target.getX(), target.getZ(), mark.x, mark.z, markRadius());
    }

    private boolean touchesContactHeight() {
        if (target == null) return false;
        AABB targetBox = target.getBoundingBox();
        double bottom = markCenter().y + targetContactHeight();
        double top = bottom + 0.68 * sizeMultiplier();
        return Double.isFinite(targetBox.minY) && Double.isFinite(targetBox.maxY)
                && targetBox.maxY >= bottom - 0.05 && targetBox.minY <= top + 0.05;
    }

    private boolean loadedGeometry() {
        if (!(level() instanceof ServerLevel serverLevel)) return false;
        AABB box = getBoundingBox();
        if (!serverLevel.getWorldBorder().isWithinBounds(box)) return false;
        int minX = Mth.floor(box.minX) >> 4, maxX = Mth.floor(box.maxX) >> 4;
        int minZ = Mth.floor(box.minZ) >> 4, maxZ = Mth.floor(box.maxZ) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
            if (!serverLevel.hasChunk(x, z)) return false;
        return true;
    }

    private boolean clearDescent(float progress) {
        Vec3 mark = markCenter();
        // The earlier hammer's head is 1.68 x .86, rotated 35 degrees, and its handle reaches
        // 2.12 above contact. A square skin includes the small settling swing as well.
        double half = sizeMultiplier();
        double contactY = mark.y + targetContactHeight();
        double currentBottom = contactY + 2.5 * (1 - progress * progress);
        AABB remainingPath = new AABB(mark.x - half, contactY, mark.z - half,
                mark.x + half, currentBottom + 2.12 * sizeMultiplier(), mark.z + half);
        return level().noBlockCollision(this, remainingPath);
    }

    private void attemptImpact() {
        if (impactAttempted || phase() != FALL || !participantsValid() || !insideMark()
                || !touchesContactHeight() || !clearDescent(1)) {
            missDuringFall();
            return;
        }
        impactAttempted = true;
        attemptingImpact = true;
        boolean accepted;
        try {
            accepted = DamageSources.applyDamage(target, damage,
                    ArcanumSpellRegistry.CRUSH.get().getDamageSource(this, owner));
        } finally {
            attemptingImpact = false;
        }
        if (!accepted || !damageConfirmed) { missDuringFall(); return; }
        setPhase(IMPACT, resultTicks);
        if (!impactSoundPlayed) {
            impactSoundPlayed = true;
            Vec3 mark = markCenter();
            level().playSound(null, mark.x, mark.y, mark.z,
                    SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.0F, 0.9F);
        }
    }

    /** Called synchronously by CrushImpact only for this entity's damage source. */
    void confirmDamage(LivingEntity damaged, float actualDamage) {
        if (attemptingImpact && phase() == FALL && target != null && damaged == target
                && Float.isFinite(actualDamage) && actualDamage > 0) damageConfirmed = true;
    }

    @Override public EntityDimensions getDimensions(Pose pose) {
        float width = Math.max(markRadius() * 2, sizeMultiplier() * 2);
        float height = targetContactHeight() + 2.5F + sizeMultiplier() * 2.12F;
        return EntityDimensions.scalable(width, height);
    }

    @Override public boolean fudgePositionAfterSizeChange(EntityDimensions previousDimensions) { return false; }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (accessor == SIZE || accessor == RADIUS || accessor == CONTACT_HEIGHT) refreshDimensions();
    }

    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public void push(double x, double y, double z) { }
    @Override public void push(Entity other) { }
    @Override public void move(MoverType type, Vec3 displacement) { }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { configured = false; }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}
