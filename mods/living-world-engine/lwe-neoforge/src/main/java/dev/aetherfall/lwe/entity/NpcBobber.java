package dev.aetherfall.lwe.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Boia da linha de pesca de um NPC. O anzol do Minecraft ({@code FishingHook}) só funciona com um jogador segurando a
 * vara, então os NPCs usam esta boia própria: é lançada, cai, flutua na água e afunda quando o peixe morde. Quem decide
 * quando morde e o que vem no anzol é o {@code Fisher}; a boia só mostra. Não é salva com o mundo.
 */
public class NpcBobber extends Entity {
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(NpcBobber.class, EntityDataSerializers.INT);
    /** Peixe mordendo: a boia afunda e espirra água. */
    private static final EntityDataAccessor<Boolean> BITING = SynchedEntityData.defineId(NpcBobber.class, EntityDataSerializers.BOOLEAN);

    public NpcBobber(EntityType<? extends NpcBobber> type, Level level) {
        super(type, level);
        noCulling = true;
    }

    public static NpcBobber cast(ServerLevel level, CivilianBody owner, Vec3 from, Vec3 velocity) {
        NpcBobber b = new NpcBobber(LweEntities.NPC_BOBBER.get(), level);
        b.entityData.set(OWNER, owner.getId());
        b.moveTo(from.x, from.y, from.z, owner.getYRot(), 0);
        b.setDeltaMovement(velocity);
        level.addFreshEntity(b);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.NEUTRAL,
                0.5f, 0.4f / (level.random.nextFloat() * 0.4f + 0.8f));
        return b;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, -1);
        builder.define(BITING, false);
    }

    @Nullable
    public CivilianBody owner() {
        return level().getEntity(entityData.get(OWNER)) instanceof CivilianBody c ? c : null;
    }

    public boolean inWater() {
        return level().getFluidState(blockPosition()).is(FluidTags.WATER);
    }

    public void setBiting(boolean biting) {
        if (biting && !entityData.get(BITING) && level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.3, getZ(), 12, 0.2, 0.05, 0.2, 0.1);
            sl.sendParticles(ParticleTypes.BUBBLE, getX(), getY(), getZ(), 6, 0.1, 0.1, 0.1, 0.05);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.25f, 1f);
        }
        entityData.set(BITING, biting);
    }

    @Override
    public void tick() {
        super.tick();
        CivilianBody owner = owner();
        if (!level().isClientSide && (owner == null || !owner.isAlive() || owner.distanceToSqr(this) > 32 * 32 || tickCount > 20 * 120)) {
            discard();
            return;
        }
        Vec3 v = getDeltaMovement();
        boolean water = inWater();
        if (water) {
            // Flutua na superfície (balança de leve); mordendo, afunda um pouco.
            double surface = blockPosition().getY() + level().getFluidState(blockPosition()).getHeight(level(), blockPosition());
            double want = surface - (entityData.get(BITING) ? 0.25 : 0.1);
            v = new Vec3(v.x * 0.6, (want - getY()) * 0.2, v.z * 0.6);
        } else {
            v = v.add(0, -0.04, 0).scale(0.98);
        }
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        if (onGround() && !water) setDeltaMovement(Vec3.ZERO);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    /** Prévia: {@code /summon livingworld:npc_bobber ~ ~ ~ {LweNearest:1b}} liga a boia ao NPC mais perto. */
    private boolean bindNearest;

    @Override
    protected void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        bindNearest = tag.getBoolean("LweNearest");
    }

    @Override
    public void baseTick() {
        if (bindNearest && !level().isClientSide) {
            bindNearest = false;
            var near = level().getEntitiesOfClass(CivilianBody.class, getBoundingBox().inflate(8));
            near.stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).ifPresent(c -> entityData.set(OWNER, c.getId()));
        }
        super.baseTick();
    }

    @Override
    protected void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {}
}
