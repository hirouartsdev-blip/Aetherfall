package dev.aetherfall.golems.entity;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.golem.GolemBody;
import dev.aetherfall.golems.golem.GolemBrain;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * O núcleo do golem: o totem da imortalidade transformado. Fica dentro do tronco, guarda a mana e comanda
 * o corpo. Se a mana acaba ou o núcleo é destruído, o corpo desmonta.
 */
public class GolemCoreEntity extends PathfinderMob {

    private static final EntityDataAccessor<Float> MANA = SynchedEntityData.defineId(GolemCoreEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> MAX_MANA = SynchedEntityData.defineId(GolemCoreEntity.class, EntityDataSerializers.FLOAT);

    private @Nullable GolemBody body;
    private @Nullable CompoundTag pendingBody;
    private final GolemBrain brain = new GolemBrain();
    private final ServerBossEvent bossBar = new ServerBossEvent(Component.translatable("entity.aethergolems.golem_core"),
            BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);

    public GolemCoreEntity(EntityType<? extends GolemCoreEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    public static GolemCoreEntity create(ServerLevel level, Vec3 root, float yaw, float mana, @Nullable Entity owner) {
        return create(level, root, yaw, mana, owner, dev.aetherfall.golems.golem.GolemKind.STONE);
    }

    public static GolemCoreEntity create(ServerLevel level, Vec3 root, float yaw, float mana, @Nullable Entity owner,
                                         dev.aetherfall.golems.golem.GolemKind kind) {
        return create(level, root, yaw, mana, owner, kind, 1.0);
    }

    public static GolemCoreEntity create(ServerLevel level, Vec3 root, float yaw, float mana, @Nullable Entity owner,
                                         dev.aetherfall.golems.golem.GolemKind kind, double scale) {
        GolemCoreEntity core = new GolemCoreEntity(AetherGolems.GOLEM_CORE.get(), level);
        core.moveTo(root.x, root.y - 0.4, root.z, yaw, 0);
        core.body = new GolemBody(new Vector3d(root.x, root.y, root.z), yaw, scale);
        core.body.setKind(kind);
        if (kind.grows()) {
            core.bossBar.setColor(BossEvent.BossBarColor.GREEN);
            core.bossBar.setName(Component.translatable("entity.aethergolems.nature_golem"));
        }
        core.entityData.set(MAX_MANA, mana);
        core.entityData.set(MANA, mana);
        if (owner != null) SummonManager.setOwner(core, owner);
        return core;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 60.0)
                .add(Attributes.ARMOR, 4.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(MANA, 0f);
        builder.define(MAX_MANA, 1f);
    }

    public float getMana() { return entityData.get(MANA); }
    public float getMaxMana() { return entityData.get(MAX_MANA); }

    public void addMana(float amount) {
        entityData.set(MANA, Math.max(0, getMana() + amount));
    }

    public @Nullable GolemBody getBody() { return body; }
    public GolemBrain brain() { return brain; }

    public boolean isSleeping() { return body != null && body.state() == GolemBody.State.SLEEPING; }

    public void sleepGolem() {
        if (body != null && level() instanceof ServerLevel sl && body.isAwake()) {
            brain.stop();
            body.sleep(sl);
        }
    }

    public void wakeGolem() {
        if (body != null && level() instanceof ServerLevel sl && body.state() == GolemBody.State.SLEEPING) {
            body.wake(sl);
        }
    }

    // ---------------------------------------------------------------- tick

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            if (tickCount % 3 == 0) {
                level().addParticle(ParticleTypes.END_ROD, getX(), getY() + 0.4, getZ(),
                        (random.nextDouble() - 0.5) * 0.05, 0.02, (random.nextDouble() - 0.5) * 0.05);
            }
            return;
        }
        if (body == null && pendingBody != null) {
            body = GolemBody.load(level, pendingBody);
            pendingBody = null;
            if (body.kind().grows()) {
                bossBar.setColor(BossEvent.BossBarColor.GREEN);
                bossBar.setName(Component.translatable("entity.aethergolems.nature_golem"));
            }
        }
        if (body == null) {
            discard();
            return;
        }

        if (body.isAwake()) brain.tick(level, this, body);
        body.tick(level);

        if (body.state() == GolemBody.State.SLEEPING) {
            // dormindo: não gasta mana; o núcleo fica no peito do monte de blocos
            Vector3d c = body.coreWorld(level);
            setPos(c.x, c.y - getBbHeight() / 2, c.z);
            setDeltaMovement(Vec3.ZERO);
        } else if (body.state() != GolemBody.State.COLLAPSING) {
            // golem da natureza: a "mana" é o tempo de vida em segundos (ele é temporário)
            float drain = body.kind().grows() ? (body.state() == GolemBody.State.ASSEMBLING && !body.hasGrownOnce() ? 0f : 1f / 20f)
                    : (float) ((GolemConfig.MANA_DRAIN_BASE.get() + GolemConfig.MANA_DRAIN_PER_BLOCK.get() * body.blockCount()) / 20.0);
            addMana(-drain);
            if (getMana() <= 0) {
                startCollapse();
                if (SummonManager.getOwner(this) instanceof ServerPlayer owner) {
                    owner.displayClientMessage(Component.translatable("message.aethergolems.collapsed"), true);
                }
            }
            Vector3d c = body.coreWorld(level);
            setPos(c.x, c.y - getBbHeight() / 2, c.z);
            setDeltaMovement(Vec3.ZERO);
        }

        bossBar.setProgress(Math.max(0, getMana() / Math.max(1, getMaxMana())));
        if (tickCount % 40 == 0) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 0.8f, 0.6f);
        }

        if (body.isDissolved()) {
            discard();
        }
    }

    private void startCollapse() {
        if (body == null || body.state() == GolemBody.State.COLLAPSING) return;
        body.collapse();
        setInvisible(true);
        boolean nature = body.kind().grows();
        level().playSound(null, getX(), getY(), getZ(), nature ? SoundEvents.AZALEA_LEAVES_BREAK : SoundEvents.TOTEM_USE, SoundSource.HOSTILE, 1.5f, 0.5f);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(nature ? ParticleTypes.CHERRY_LEAVES : ParticleTypes.TOTEM_OF_UNDYING, getX(), getY(), getZ(), 60, 0.5, 0.5, 0.5, 0.6);
        }
        bossBar.removeAllPlayers();
    }

    // ---------------------------------------------------------------- dano

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypes.DROWN)) {
            return false;
        }
        if (body != null && body.state() == GolemBody.State.COLLAPSING) return false;
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        startCollapse();
    }

    @Override
    protected void tickDeath() {
        // O núcleo morto continua existindo (invisível) até o corpo terminar de cair e se desfazer.
        if (body == null || body.isDissolved()) {
            super.tickDeath();
        }
    }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected void doPush(Entity entity) {}

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public boolean isPickable() { return !isInvisible(); }

    // ---------------------------------------------------------------- barra de chefe

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (body == null || body.state() != GolemBody.State.COLLAPSING) bossBar.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossBar.removePlayer(player);
    }

    // ---------------------------------------------------------------- salvar

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("GolemMana", getMana());
        tag.putFloat("GolemMaxMana", getMaxMana());
        tag.put("GolemBrain", brain.save());
        if (body != null) tag.put("GolemBody", body.save());
        else if (pendingBody != null) tag.put("GolemBody", pendingBody);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(MAX_MANA, tag.getFloat("GolemMaxMana"));
        entityData.set(MANA, tag.getFloat("GolemMana"));
        if (tag.contains("GolemBrain")) brain.load(tag.getCompound("GolemBrain"));
        if (tag.contains("GolemBody")) pendingBody = tag.getCompound("GolemBody");
    }

    public boolean isOwnedBy(Player player) {
        return SummonManager.getOwner(this) == player;
    }
}
