package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.ai.FleeDanger;
import dev.aetherfall.lwe.entity.ai.RoutineStep;
import dev.aetherfall.lwe.sim.guard.GearTier;
import dev.aetherfall.lwe.sim.guard.GuardDuty;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.tslat.smartbrainlib.api.SmartBrainOwner;
import net.tslat.smartbrainlib.api.core.BrainActivityGroup;
import net.tslat.smartbrainlib.api.core.SmartBrainProvider;
import net.tslat.smartbrainlib.api.core.behaviour.FirstApplicableBehaviour;
import net.tslat.smartbrainlib.api.core.behaviour.custom.attack.AnimatableMeleeAttack;
import net.tslat.smartbrainlib.api.core.behaviour.custom.look.LookAtTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.move.FloatToSurfaceOfFluid;
import net.tslat.smartbrainlib.api.core.behaviour.custom.move.MoveToWalkTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.path.SetWalkTargetToAttackTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.target.InvalidateAttackTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.target.SetPlayerLookTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.target.TargetOrRetaliate;
import net.tslat.smartbrainlib.api.core.sensor.ExtendedSensor;
import net.tslat.smartbrainlib.api.core.sensor.vanilla.HurtBySensor;
import net.tslat.smartbrainlib.api.core.sensor.vanilla.NearbyLivingEntitySensor;
import net.tslat.smartbrainlib.api.core.sensor.vanilla.NearbyPlayersSensor;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.Optional;

/**
 * Corpo de um membro de uma sociedade (Goblin, Ogro…): modelo e animações do GeckoLib e IA do
 * SmartBrainLib. Toda decisão de rotina vem da simulação ({@link WorldSim#activityOf}), para que o
 * corpo e a Persona distante sigam exatamente a mesma regra.
 */
public class CivilianBody extends PersonaBody implements GeoEntity, SmartBrainOwner<CivilianBody> {
    /** Atividade atual (ordinal de {@link Activity}; -1 = nenhuma), enviada ao cliente para a animação. */
    private static final EntityDataAccessor<Byte> ACTIVITY = SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.BYTE);
    /** Comendo neste momento (para a animação de comer). */
    private static final EntityDataAccessor<Boolean> EATING = SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.BOOLEAN);
    /** Agarrado numa corda (pose de escalada, sem animação de andar). */
    private static final EntityDataAccessor<Boolean> ON_ROPE = SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.BOOLEAN);
    /** Mãos ocupadas de verdade: 0 nada, 2 girando uma manivela. */
    private static final EntityDataAccessor<Byte> HANDS = SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.BYTE);
    public static final byte HANDS_CRANK = 2;
    /** Segurando o timão da nave (capitão): pose de mãos no volante, braços acompanhando o giro. */
    public static final byte HANDS_HELM = 3;
    /** Pescando: as duas mãos juntas na frente, segurando a vara no meio (pose de Villager). */
    public static final byte HANDS_FISH = 4;
    /** Vigia puxando o arco / carregando a besta (ver {@link LookoutArcher}). */
    public static final byte HANDS_BOW = 5, HANDS_CROSSBOW = 6;
    /** Mãos à vontade segurando o que tem (vigia com a luneta baixada, andando). */
    public static final byte HANDS_REST = 7;
    /** Lazer da vila ({@link dev.aetherfall.lwe.life.VillageLeisure}): sentado num assento de verdade (banco, escada, laje) e conversando. */
    public static final byte HANDS_SIT = 20, HANDS_TALK = 21;
    /**
     * Música em grupo ({@link dev.aetherfall.lwe.music.GroupMusic}): tocando, dançando, batendo palma (ou cantando) e
     * rindo. Tocando com instrumento do Immersive Melodies na mão, o corpo de jogador usa a animação do próprio mod.
     */
    public static final byte HANDS_PLAY = 22, HANDS_DANCE = 23, HANDS_CLAP = 24, HANDS_LAUGH = 25;
    /** Ogro pescando com lança (parado na margem, golpe para baixo na água). */
    public static final byte HANDS_SPEAR = 26;
    /** Criança da vila (item 2.2): o corpo aparece menor e brinca em vez de trabalhar. */
    private static final EntityDataAccessor<Boolean> CHILD = SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.BOOLEAN);

    public boolean isChild() {
        return entityData.get(CHILD);
    }
    /** Vigia: luneta e arma de longe. */
    public final LookoutArcher.State archer = new LookoutArcher.State();
    /** Combate tático: escudo, formação, bando Goblin, Ogro (ver pacote {@code combat}). Não vai no save. */
    public final dev.aetherfall.lwe.combat.CombatState combat = new dev.aetherfall.lwe.combat.CombatState();
    /** Mago em luta (ver {@link dev.aetherfall.lwe.magic.MageCombat}). */
    private final dev.aetherfall.lwe.magic.MageCombat.State mage = new dev.aetherfall.lwe.magic.MageCombat.State();
    /** Magia que está lançando agora (id do Iron's), para o cliente tocar a animação. Vazio = nenhuma. */
    private static final EntityDataAccessor<String> CASTING = SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.STRING);

    public dev.aetherfall.lwe.magic.MageCombat.State mageState() { return mage; }
    public String castingSpell() { return entityData.get(CASTING); }
    public boolean isCastingSpell() { return !castingSpell().isEmpty(); }
    public void setCastingSpell(String id) { if (!castingSpell().equals(id)) entityData.set(CASTING, id); }

    public boolean isLookout() {
        return LookoutArcher.isLookout(this);
    }
    /** Ângulo do timão em graus (o mesmo que o capitão manda para o volante), para os braços girarem junto. */
    private static final EntityDataAccessor<Float> HELM_ANGLE = SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.FLOAT);
    /** Mochila nas costas (aventureiro; desenhada pelo Sophisticated Backpacks, se instalado). */
    private static final EntityDataAccessor<net.minecraft.world.item.ItemStack> BACKPACK =
            SynchedEntityData.defineId(CivilianBody.class, EntityDataSerializers.ITEM_STACK);

    static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    static final RawAnimation RUN = RawAnimation.begin().thenLoop("run");
    static final RawAnimation EAT = RawAnimation.begin().thenLoop("eat");
    static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("attack");
    static final RawAnimation CLIMB = RawAnimation.begin().thenLoop("climb");
    static final RawAnimation CRANK = RawAnimation.begin().thenLoop("crank");
    static final RawAnimation HELM = RawAnimation.begin().thenLoop("helm");
    static final RawAnimation FISH = RawAnimation.begin().thenLoop("fish");
    static final RawAnimation SIT = RawAnimation.begin().thenLoop("sit");
    static final RawAnimation SIT_EAT = RawAnimation.begin().thenLoop("sit_eat");
    static final RawAnimation TALK = RawAnimation.begin().thenLoop("talk");
    static final RawAnimation PLAY = RawAnimation.begin().thenLoop("play");
    static final RawAnimation DANCE = RawAnimation.begin().thenLoop("dance");
    static final RawAnimation CLAP = RawAnimation.begin().thenLoop("clap");
    static final RawAnimation LAUGH = RawAnimation.begin().thenLoop("laugh");
    static final RawAnimation SPEAR = RawAnimation.begin().thenLoop("spear");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private int eatingTicks;

    public CivilianBody(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder goblinAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 14.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 2.0)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    public static AttributeSupplier.Builder villagerAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 3.0)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    public static AttributeSupplier.Builder pillagerAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 24.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.ATTACK_DAMAGE, 5.0)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    /**
     * Campeão Villager: feito para enfrentar o Ogro de igual para igual (pedido do dono). O Ogro tem 60 de vida, 9 de
     * dano, anda a 0,23 e quase não é empurrado. O Campeão tem a mesma vida, bate parecido, anda mais rápido (0,31) e
     * aguenta empurrão igual; a armadura vestida e o bônus de quem luta (+12 de vida, +4 de dano) o deixam um pouco à
     * frente, e o Ogro compensa com o golpe que empurra longe. Com o kit: 72 de vida e 12 de dano mais o machado.
     */
    public static AttributeSupplier.Builder championAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 60.0)
                .add(Attributes.MOVEMENT_SPEED, 0.31)
                .add(Attributes.ATTACK_DAMAGE, 8.0)
                .add(Attributes.ATTACK_KNOCKBACK, 1.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
                .add(Attributes.STEP_HEIGHT, 1.0)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    public static AttributeSupplier.Builder ogreAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 60.0)
                .add(Attributes.MOVEMENT_SPEED, 0.23)
                .add(Attributes.ATTACK_DAMAGE, 9.0)
                .add(Attributes.ATTACK_KNOCKBACK, 1.2)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
                .add(Attributes.STEP_HEIGHT, 1.0)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ACTIVITY, (byte) -1);
        builder.define(CHILD, false);
        builder.define(EATING, false);
        builder.define(ON_ROPE, false);
        builder.define(HANDS, (byte) 0);
        builder.define(CASTING, "");
        builder.define(HELM_ANGLE, 0f);
        builder.define(BACKPACK, net.minecraft.world.item.ItemStack.EMPTY);
    }

    /** Mochila nas costas (vazia: nenhuma). */
    public net.minecraft.world.item.ItemStack backpack() {
        return entityData.get(BACKPACK);
    }

    public void setBackpack(net.minecraft.world.item.ItemStack st) {
        if (!net.minecraft.world.item.ItemStack.matches(backpack(), st)) entityData.set(BACKPACK, st.copy());
    }

    @Override
    protected void registerGoals() {
        // Sem Goals: a IA é o Brain do SmartBrainLib.
    }

    // ------------------------------------------------------------------ ligação com a simulação

    public Optional<WorldSim> sim() {
        return LweServer.get().flatMap(LweServer::sim);
    }

    public Optional<Persona> persona() {
        return personaId().flatMap(id -> sim().flatMap(s -> s.personas().get(id)));
    }

    public Optional<ProfessionDef> profession() {
        return persona().flatMap(p -> sim().flatMap(s -> s.professionOf(p)));
    }

    /** Anda armado e defende o assentamento (guerreiros, guardas). */
    public boolean isFighter() {
        return profession().map(ProfessionDef::armed).orElse(false);
    }

    /** Alvo que não vale manter: morto, longe, ou o NPC não luta (quem não luta foge, ver FleeDanger). */
    boolean staleTarget(LivingEntity t) {
        // Atirador mira de mais longe; em batalha, ninguém larga o inimigo a 40 blocos (arqueiro no morro).
        double leash = dev.aetherfall.lwe.combat.CombatBrain.inBattle(this) ? dev.aetherfall.lwe.combat.CombatBrain.SIGHT : dev.aetherfall.lwe.combat.CombatRoles.ranged(this) ? 34 : 24;
        return !t.isAlive() || distanceToSqr(t) > leash * leash || !isFighter();
    }

    /** Esquece o alvo de luta (no corpo e na memória do cérebro). */
    public void dropTarget() {
        setTarget(null);
        getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
    }

    /** Item largado por um jogador que este aldeão foi buscar ({@link dev.aetherfall.lwe.economy.Gleaner}); não é salvo. */
    @javax.annotation.Nullable private java.util.UUID pickupTarget;

    public void assignPickup(@javax.annotation.Nullable java.util.UUID item) { pickupTarget = item; }

    @javax.annotation.Nullable public java.util.UUID pickupTarget() { return pickupTarget; }

    /** Árvore que o coletor foi mandado cortar (não é salva: some se o corpo sair do mundo). */
    @javax.annotation.Nullable private net.minecraft.core.BlockPos treeTarget;
    /** Bloco que está quebrando com a ferramenta, como um jogador ({@link HandWork}). */
    @javax.annotation.Nullable private HandWork handWork;

    @javax.annotation.Nullable public HandWork handWork() { return handWork; }

    /** Começa a quebrar {@code work.pos()} (troca o trabalho anterior, se era outro bloco). */
    public void startHandWork(HandWork work) {
        if (handWork != null && handWork.pos().equals(work.pos())) return;
        if (handWork != null && level() instanceof net.minecraft.server.level.ServerLevel sl) handWork.stop(sl, this);
        handWork = work;
    }

    public void stopHandWork() {
        if (handWork != null && level() instanceof net.minecraft.server.level.ServerLevel sl) handWork.stop(sl, this);
        handWork = null;
    }
    private long choppingSince = -1;

    public void assignTree(net.minecraft.core.BlockPos base) {
        treeTarget = base;
        choppingSince = -1;
    }

    @javax.annotation.Nullable public net.minecraft.core.BlockPos treeTarget() { return treeTarget; }

    public void clearTreeTarget() {
        treeTarget = null;
        choppingSince = -1;
    }

    public long choppingSince() { return choppingSince; }

    // Progresso na caminhada até a mina: se não chega mais perto, desvia ou (sem ninguém vendo) pula o obstáculo.
    private double tripBest = Double.MAX_VALUE;
    private long tripSince = -1;
    /** Registra a distância atual até o destino e devolve há quantos ticks ela não melhora 2 blocos. */
    public long tripStalled(double dist, long now) {
        if (tripSince < 0 || dist < tripBest - 2) { tripBest = dist; tripSince = now; return 0; }
        return now - tripSince;
    }
    public void resetTrip() { tripBest = Double.MAX_VALUE; tripSince = -1; }
    /** Para o diagnóstico: melhor distância até a mina e desde quando. */
    public String tripDebug(long now) { return tripSince < 0 ? "-" : String.format(java.util.Locale.ROOT, "melhor %.0f há %d ticks", tripBest, now - tripSince); }

    /** Animal que o criador está levando na guia para o estábulo (não é salvo). */
    @javax.annotation.Nullable private net.minecraft.world.entity.animal.Animal captureTarget;
    private long captureSince;

    public void assignCapture(net.minecraft.world.entity.animal.Animal a, long now) {
        captureTarget = a;
        captureSince = now;
    }

    @javax.annotation.Nullable public net.minecraft.world.entity.animal.Animal captureTarget() { return captureTarget; }
    public long captureSince() { return captureSince; }
    public void clearCapture() { captureTarget = null; }

    /** Anda até um ponto exato (sem mudar a altura para a superfície), se o chunk estiver carregado. */
    public void walkExactlyTo(net.minecraft.world.phys.Vec3 target, float speed) {
        if (!level().hasChunk(net.minecraft.core.SectionPos.blockToSectionCoord(target.x), net.minecraft.core.SectionPos.blockToSectionCoord(target.z))) return;
        net.tslat.smartbrainlib.util.BrainUtils.setMemory(this, net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                new net.minecraft.world.entity.ai.memory.WalkTarget(target, speed, 1));
    }

    /** Pesca em andamento (ver {@code Fisher}); não é salva. */
    @javax.annotation.Nullable public dev.aetherfall.lwe.gather.Fisher.Trip fishing;

    /** Bloco que o minerador está cavando (não é salvo). Usa o mesmo relógio do machado. */
    @javax.annotation.Nullable private net.minecraft.core.BlockPos mineTarget;

    public void assignMine(net.minecraft.core.BlockPos pos) {
        mineTarget = pos;
        choppingSince = -1;
    }

    @javax.annotation.Nullable public net.minecraft.core.BlockPos mineTarget() { return mineTarget; }

    public void clearMineTarget() {
        mineTarget = null;
        choppingSince = -1;
    }
    public void startChopping(long now) { choppingSince = now; }

    public Optional<Activity> activity() {
        byte b = entityData.get(ACTIVITY);
        return b < 0 || b >= Activity.values().length ? Optional.empty() : Optional.of(Activity.values()[b]);
    }

    public void setActivity(Activity a) {
        entityData.set(ACTIVITY, (byte) a.ordinal());
    }

    private int handsTicks;

    /**
     * Mãos ocupadas por mais {@code ticks} (quem está fazendo algo chama de novo enquanto faz). Sem isso o corpo
     * fica parado com as mãos livres: a animação de trabalho só toca quando há trabalho de verdade.
     */
    /**
     * Começou a andar: levanta (ninguém anda na pose de sentado). Chamado a cada tick no servidor. Também levanta quem
     * foi empurrado, está na água ou montado, e acorda quem está deitado e precisa sair da cama.
     */
    void standUpIfWalking() {
        if (hands() == HANDS_SIT && (getNavigation().isInProgress() || getDeltaMovement().horizontalDistanceSqr() > 0.004
                || isInWater() || isPassenger()))
            releaseHands(HANDS_SIT);
        wakeIfNeeded();
    }

    // ------------------------------------------------------------------ dormir na cama (a pose do jogador deitado)

    /**
     * Deita na cama (a cabeceira em {@code bed}) como o jogador: a pose de dormir do próprio jogo, e as animações de
     * deitar dos pacotes de modelo (EMF) também valem. Não marca a cama como ocupada (o corpo pode sumir quando o
     * jogador vai embora, e a cama ficaria "ocupada" para sempre). Falso se não deu: sem cama, cama de outro (alguém
     * já deitado nela, morador ou jogador).
     */
    public boolean lieInBed(net.minecraft.core.BlockPos bed) {
        if (isSleeping()) return getSleepingPos().filter(bed::equals).isPresent();
        var st = level().getBlockState(bed);
        if (!(st.getBlock() instanceof net.minecraft.world.level.block.BedBlock)
                || st.getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) return false;
        if (!level().getEntitiesOfClass(CivilianBody.class, new net.minecraft.world.phys.AABB(bed).inflate(1.5),
                b -> b != this && b.getSleepingPos().filter(bed::equals).isPresent()).isEmpty()) return false;
        if (isPassenger()) stopRiding();
        getNavigation().stop();
        net.tslat.smartbrainlib.util.BrainUtils.clearMemory(this, net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        handsTicks = 0;
        entityData.set(HANDS, (byte) 0);
        // Deitado com a cabeça no travesseiro, olhando para o pé da cama (como o jogador).
        float yaw = st.getValue(net.minecraft.world.level.block.BedBlock.FACING).getOpposite().toYRot();
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        setPose(net.minecraft.world.entity.Pose.SLEEPING);
        setPos(bed.getX() + 0.5, bed.getY() + 0.6875, bed.getZ() + 0.5);
        setSleepingPos(bed);
        setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        hasImpulse = true;
        return true;
    }

    /** Levanta da cama e fica de pé ao lado dela (como o do jogo, mas sem mexer no "ocupada" da cama). */
    @Override
    public void stopSleeping() {
        getSleepingPos().filter(level()::hasChunkAt).ifPresent(bed -> {
            var st = level().getBlockState(bed);
            if (st.getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
                net.minecraft.world.phys.Vec3 up = net.minecraft.world.level.block.BedBlock.findStandUpPosition(getType(), level(), bed,
                        st.getValue(net.minecraft.world.level.block.BedBlock.FACING), getYRot())
                        .orElseGet(() -> net.minecraft.world.phys.Vec3.atBottomCenterOf(bed.above()));
                setPos(up.x, up.y, up.z);
            }
        });
        setPose(net.minecraft.world.entity.Pose.STANDING);
        clearSleepingPos();
    }

    /** Deitado, a cabeça não segue quem passa (ficava girando no travesseiro). */
    @Override
    public int getHeadRotSpeed() {
        return isSleeping() ? 0 : super.getHeadRotSpeed();
    }

    /** Acorda quando não é mais hora de dormir ou quando algo o tira da cama (luta, caminho, fuga, posto, água). */
    private void wakeIfNeeded() {
        if (!isSleeping() || level().isClientSide) return;
        if (activity().orElse(null) != Activity.SLEEP || getTarget() != null || onDuty() || isPassenger() || isInWater()
                || getNavigation().isInProgress()
                || net.tslat.smartbrainlib.util.BrainUtils.hasMemory(this, net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET))
            stopSleeping();
    }

    public void busyHands(byte kind, int ticks) {
        // Mesma pose: estende. Pose nova: vale o tempo dela (antes o tempo longo de uma pose passava para a outra).
        handsTicks = entityData.get(HANDS) == kind ? Math.max(handsTicks, ticks) : ticks;
        if (entityData.get(HANDS) != kind) entityData.set(HANDS, kind);
    }

    public byte hands() {
        return entityData.get(HANDS);
    }

    /** Solta as mãos se ainda estiverem em {@code kind} (levantar do banco, acabar a conversa). */
    public void releaseHands(byte kind) {
        if (entityData.get(HANDS) == kind) {
            handsTicks = 0;
            entityData.set(HANDS, (byte) 0);
        }
    }

    /** Curso máximo do timão (graus) que vira giro máximo dos braços. */
    public static final float HELM_MAX = 45f;

    /**
     * O capitão está no timão girando-o até {@code degrees} (o controle da nave chama de novo a cada poucos ticks).
     * Parando de chamar, as mãos soltam o volante sozinhas.
     */
    public void holdHelm(float degrees) {
        busyHands(HANDS_HELM, 20);
        float d = net.minecraft.util.Mth.clamp(degrees, -HELM_MAX, HELM_MAX);
        // Só manda ao cliente quando muda de verdade (o capitão corrige um pouquinho o tempo todo).
        if (Math.abs(entityData.get(HELM_ANGLE) - d) > 0.5f) entityData.set(HELM_ANGLE, d);
    }

    /*
     * No cliente, o giro dos braços segue o ângulo do timão em duas etapas de suavização (começa e termina devagar,
     * sem trancos), e "helmGrip" sobe e desce quando o capitão pega ou larga o volante.
     */
    private float helmA, helmB, helmBPrev, helmGrip, helmGripPrev;

    private void tickHelmSmoothing() {
        boolean holding = hands() == HANDS_HELM;
        float target = holding ? entityData.get(HELM_ANGLE) / HELM_MAX : 0f;
        helmBPrev = helmB;
        helmGripPrev = helmGrip;
        helmA += (target - helmA) * 0.12f;
        helmB += (helmA - helmB) * 0.12f;
        helmGrip += ((holding ? 1f : 0f) - helmGrip) * 0.15f;
    }

    /** Giro dos braços no timão de -1 a 1 (positivo = timão positivo), já suavizado, no instante do quadro. */
    public float helmTurn(float partial) {
        return net.minecraft.util.Mth.lerp(partial, helmBPrev, helmB);
    }

    /** Quanto o capitão está "com as mãos no volante" (0 a 1), para entrar e sair do giro sem pulo. */
    public float helmGrip(float partial) {
        return net.minecraft.util.Mth.lerp(partial, helmGripPrev, helmGrip);
    }

    private int lastWorkAt = -10_000;

    /** Pôs um bloco de obra nos últimos 10 s (está trabalhando no canteiro, mesmo parado no lugar). */
    public boolean workedRecently() {
        return tickCount - lastWorkAt < 200;
    }

    /** Item que o construtor segura enquanto põe blocos (some sozinho quando ele para). */
    private int workItemTicks;

    /** Segura {@code stack} na mão por alguns segundos (o bloco que está colocando). Nunca cai no chão. */
    public void holdForWork(net.minecraft.world.item.ItemStack stack) {
        lastWorkAt = tickCount;
        if (!getMainHandItem().isEmpty() && workItemTicks <= 0) return; // já segura outra coisa (arma de guarda...)
        setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stack);
        setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0f);
        workItemTicks = 60;
    }

    public boolean isEating() {
        return entityData.get(EATING);
    }

    /** Começa a animação de comer por alguns segundos. */
    public void startEating(int ticks) {
        eatingTicks = ticks;
        entityData.set(EATING, true);
    }

    /**
     * Para prévias e para administradores: {@code /summon livingworld:goblin ~ ~ ~ {LwePose:"work"}}
     * cria um corpo sem Persona parado na animação pedida ({@code "fish"}: pose de pesca).
     */
    @Override
    public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("LwePose")) {
            String pose = tag.getString("LwePose").toUpperCase(java.util.Locale.ROOT);
            if (pose.equals("EAT")) startEating(Integer.MAX_VALUE);
            else if (pose.equals("FISH")) busyHands(HANDS_FISH, Integer.MAX_VALUE);
            else if (pose.equals("BOW")) busyHands(HANDS_BOW, Integer.MAX_VALUE);
            else if (pose.equals("HELM")) busyHands(HANDS_HELM, Integer.MAX_VALUE);
            else if (pose.equals("CRANK")) busyHands(HANDS_CRANK, Integer.MAX_VALUE);
            else if (pose.equals("BLOCK") && getOffhandItem().is(net.minecraft.world.item.Items.SHIELD))
                startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND); // prévia: escudo levantado
            else if (pose.equals("CROSSBOW")) busyHands(HANDS_CROSSBOW, Integer.MAX_VALUE);
            else if (pose.equals("SIT")) busyHands(HANDS_SIT, Integer.MAX_VALUE);
            else if (pose.equals("SIT_EAT")) { busyHands(HANDS_SIT, Integer.MAX_VALUE); startEating(Integer.MAX_VALUE); }
            else if (pose.equals("TALK")) busyHands(HANDS_TALK, Integer.MAX_VALUE);
            else if (pose.equals("PLAY")) busyHands(HANDS_PLAY, Integer.MAX_VALUE);
            else if (pose.equals("DANCE")) busyHands(HANDS_DANCE, Integer.MAX_VALUE);
            else if (pose.equals("CLAP")) busyHands(HANDS_CLAP, Integer.MAX_VALUE);
            else if (pose.equals("LAUGH")) busyHands(HANDS_LAUGH, Integer.MAX_VALUE);
            else if (pose.equals("SPEAR")) busyHands(HANDS_SPEAR, Integer.MAX_VALUE);
            if (tag.getBoolean("LweChild")) entityData.set(CHILD, true); // prévia: corpo de criança
            else for (Activity a : Activity.values()) if (a.name().equals(pose)) setActivity(a);
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (softLanding && onGround()) softLanding = false;
        if (level().isClientSide) tickHelmSmoothing();
        if (!level().isClientSide && eatingTicks > 0 && --eatingTicks == 0) entityData.set(EATING, false);
        if (!level().isClientSide && handsTicks > 0 && --handsTicks == 0) entityData.set(HANDS, (byte) 0);
        if (!level().isClientSide && workItemTicks > 0 && --workItemTicks == 0)
            setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
    }

    private static final net.minecraft.resources.ResourceLocation ARMS =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(dev.aetherfall.lwe.LivingWorld.MOD_ID, "armed");

    /** Equipamento que o mod deu (para tirar só o que é nosso quando ele deixa de ser armado). */
    private final java.util.EnumSet<net.minecraft.world.entity.EquipmentSlot> kitSlots =
            java.util.EnumSet.noneOf(net.minecraft.world.entity.EquipmentSlot.class);

    /**
     * Quem é armado (guarda, soldado, guerreiro, Campeão) anda com arma e armadura de verdade, que aparecem no modelo
     * (ver {@code NpcArmorLayer}) e protegem pelas regras do Minecraft. O material evolui com a vila e com cada um (ver
     * {@link GearTier}): a cada 2 segundos o corpo confere e troca as peças que mudaram. Quem deixa de ser armado
     * devolve tudo. Vigia com luneta na mão fica com a luneta (quem põe e tira é o posto de vigia).
     */
    /** Põe arma e armadura agora (quem cria o corpo e precisa dele pronto na hora, como a luta encenada). */
    public void equipNow() {
        refreshArms();
    }

    void refreshArms() {
        boolean armed = isFighter();
        var hp = getAttribute(Attributes.MAX_HEALTH);
        boolean has = hp != null && hp.hasModifier(ARMS);
        if (armed) {
            Kit kit = Kit.of(this, gearMaterial());
            if (isLookout()) {
                // Vigia: as duas mãos são da luneta e da arma de longe (LookoutArcher).
                kit.items().remove(net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                kit.items().remove(net.minecraft.world.entity.EquipmentSlot.OFFHAND);
            }
            if (!has) {
                add(Attributes.MAX_HEALTH, 12);
                add(Attributes.ATTACK_DAMAGE, 4);
                // Corpo grande demais para as peças (Ogro): a proteção continua, só que sem aparecer.
                if (kit.armorless()) add(Attributes.ARMOR, 6);
                if (workItemTicks > 0) workItemTicks = 0;
            }
            // Equipamento pessoal (achado na masmorra e melhor que o da vila): fica no lugar do kit.
            var personal = personalGear();
            if (personal != null) dev.aetherfall.lwe.compat.CuriosCompat.restore(this, personal.curios);
            setBackpack(personal != null ? personal.backpack : net.minecraft.world.item.ItemStack.EMPTY);
            if (personal != null) for (var pe : personal.slots.entrySet()) {
                var slot = pe.getKey();
                if (isLookout() && (slot == net.minecraft.world.entity.EquipmentSlot.MAINHAND || slot == net.minecraft.world.entity.EquipmentSlot.OFFHAND)) continue;
                if (!net.minecraft.world.item.ItemStack.matches(getItemBySlot(slot), pe.getValue())) {
                    setItemSlot(slot, pe.getValue().copy());
                    setDropChance(slot, 0f);
                }
                kitSlots.add(slot);
            }
            for (var e : kit.items().entrySet()) {
                var slot = e.getKey();
                if (personal != null && personal.slots.containsKey(slot)) continue;
                var cur = getItemBySlot(slot);
                if (cur.is(e.getValue())) continue;
                if (slot == net.minecraft.world.entity.EquipmentSlot.MAINHAND && cur.is(net.minecraft.world.item.Items.SPYGLASS)) continue;
                if (!cur.isEmpty() && !kitSlots.contains(slot) && workItemTicks <= 0) continue; // não é nosso: não mexe
                setItemSlot(slot, new net.minecraft.world.item.ItemStack(e.getValue()));
                setDropChance(slot, 0f);
                kitSlots.add(slot);
            }
            // Peça que saiu do kit (mudou de corpo): tira.
            for (var it = kitSlots.iterator(); it.hasNext(); ) {
                var slot = it.next();
                if (kit.items().containsKey(slot) || personal != null && personal.slots.containsKey(slot)) continue;
                if (isLookout() && (slot == net.minecraft.world.entity.EquipmentSlot.MAINHAND || slot == net.minecraft.world.entity.EquipmentSlot.OFFHAND)) {
                    it.remove();
                    continue;
                }
                if (!getItemBySlot(slot).is(net.minecraft.world.item.Items.SPYGLASS)) setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
                it.remove();
            }
            if (!has) setHealth(getMaxHealth());
        } else if (has) {
            for (var a : List.of(Attributes.MAX_HEALTH, Attributes.ARMOR, Attributes.ATTACK_DAMAGE)) {
                var inst = getAttribute(a);
                if (inst != null) inst.removeModifier(ARMS);
            }
            if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
            for (var slot : kitSlots) {
                if (!getItemBySlot(slot).is(net.minecraft.world.item.Items.SPYGLASS)) setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
            }
            kitSlots.clear();
            retreating = false;
        }
    }

    /** Equipamento pessoal salvo (o que este NPC achou e vestiu), ou nulo. */
    @javax.annotation.Nullable
    public dev.aetherfall.lwe.combat.loot.LootSavedData.Gear personalGear() {
        if (!(level() instanceof net.minecraft.server.level.ServerLevel sl)) return null;
        var id = personaId().orElse(null);
        return id == null ? null : dev.aetherfall.lwe.combat.loot.LootSavedData.get(sl.getServer()).gearOf(id);
    }

    /** Material do equipamento: patente de cada um (experiência) e teto do nível da vila. Sem Persona (prévia): ferro. */
    public GearTier.Material gearMaterial() {
        var p = persona().orElse(null);
        if (p == null) return GearTier.Material.IRON;
        boolean elite = profession().map(d -> d.combat() > 1f).orElse(false);
        int tier = sim().flatMap(s -> s.homeOf(p)).map(h -> h.tier().ordinal()).orElse(2);
        return GearTier.of(p.veterancy(), elite, tier);
    }

    /** Derrotou um inimigo: ganha experiência (a patente e o equipamento sobem com ela). */
    @Override
    public boolean killedEntity(net.minecraft.server.level.ServerLevel level, LivingEntity victim) {
        boolean r = super.killedEntity(level, victim);
        if (isFighter() && (victim instanceof Enemy || victim instanceof CivilianBody)) persona().ifPresent(p -> p.addVeterancy(1));
        return r;
    }

    /**
     * Arma e armadura de quem luta, por corpo e material. Peças comuns do Minecraft: servem em qualquer pack. Quanto
     * melhor o material, mais peças: couro e malha só capacete e peito; ferro ganha botas; diamante e netherite, o
     * conjunto inteiro. O Campeão sempre veste o conjunto inteiro (o modelo dele desenha a própria armadura, na cor
     * do material).
     */
    public record Kit(java.util.Map<net.minecraft.world.entity.EquipmentSlot, net.minecraft.world.item.Item> items, boolean armorless) {
        static Kit of(CivilianBody b, GearTier.Material m) {
            var map = new java.util.EnumMap<net.minecraft.world.entity.EquipmentSlot, net.minecraft.world.item.Item>(net.minecraft.world.entity.EquipmentSlot.class);
            var t = b.getType();
            if (dev.aetherfall.lwe.magic.MageCombat.isMage(b)) return dev.aetherfall.lwe.magic.MageKit.of(b, map);
            if (t == LweEntities.OGRE.get()) {
                // Ogro: machado e armadura feita sob medida no modelo (aparece na cor do material).
                map.put(net.minecraft.world.entity.EquipmentSlot.MAINHAND, weapon(b, m, axe(m)));
                for (var slot : List.of(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                        net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET))
                    map.put(slot, armor(m, slot));
                return new Kit(map, false);
            }
            if (t == LweEntities.VILLAGER_GUARD.get()) {
                // Guarda Villager: a armadura é desenhada pelo modelo (cor do material); as peças vestidas protegem.
                // Atirador Villager: arco (o Pillager usa besta).
                map.put(net.minecraft.world.entity.EquipmentSlot.MAINHAND, dev.aetherfall.lwe.combat.CombatRoles.crossbowman(b)
                        ? net.minecraft.world.item.Items.BOW : weapon(b, m, sword(m)));
                // Arma grande é de duas mãos: sem escudo.
                if (!(WeaponPool.large(map.get(net.minecraft.world.entity.EquipmentSlot.MAINHAND)) || dev.aetherfall.lwe.compat.SimplySwordsCompat.twoHanded(map.get(net.minecraft.world.entity.EquipmentSlot.MAINHAND)))
                        && map.get(net.minecraft.world.entity.EquipmentSlot.MAINHAND) != net.minecraft.world.item.Items.BOW)
                    map.put(net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.item.Items.SHIELD);
                for (var slot : List.of(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                        net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET))
                    map.put(slot, armor(m, slot));
                return new Kit(map, false);
            }
            if (t == LweEntities.VILLAGER_CHAMPION.get()) {
                map.put(net.minecraft.world.entity.EquipmentSlot.MAINHAND, weapon(b, m, axe(m)));
                for (var slot : List.of(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                        net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET))
                    map.put(slot, armor(m, slot));
                return new Kit(map, false);
            }
            map.put(net.minecraft.world.entity.EquipmentSlot.MAINHAND, weapon(b, m, sword(m)));
            map.put(net.minecraft.world.entity.EquipmentSlot.HEAD, armor(m, net.minecraft.world.entity.EquipmentSlot.HEAD));
            if (dev.aetherfall.lwe.combat.CombatRoles.crossbowman(b))
                map.put(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.Items.CROSSBOW); // besteiro
            map.put(net.minecraft.world.entity.EquipmentSlot.CHEST, armor(m, net.minecraft.world.entity.EquipmentSlot.CHEST));
            if (m.ordinal() >= GearTier.Material.IRON.ordinal())
                map.put(net.minecraft.world.entity.EquipmentSlot.FEET, armor(m, net.minecraft.world.entity.EquipmentSlot.FEET));
            if (m.ordinal() >= GearTier.Material.DIAMOND.ordinal())
                map.put(net.minecraft.world.entity.EquipmentSlot.LEGS, armor(m, net.minecraft.world.entity.EquipmentSlot.LEGS));
            // Escudo na outra mão (quem tem corpo de gente, menos o Goblin; o Pillager também, pedido do dono para a
            // parede de escudos). Arma grande e besta são de duas mãos.
            var main = map.get(net.minecraft.world.entity.EquipmentSlot.MAINHAND);
            if (t != LweEntities.GOBLIN.get() && main != net.minecraft.world.item.Items.CROSSBOW && !WeaponPool.large(main) && !dev.aetherfall.lwe.compat.SimplySwordsCompat.twoHanded(main))
                map.put(net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.item.Items.SHIELD);
            return new Kit(map, false);
        }

        /** Arma de outro mod, do tamanho do corpo e da patente (ver {@link WeaponPool}); sem nenhuma, {@code vanilla}. */
        static net.minecraft.world.item.Item weapon(CivilianBody b, GearTier.Material m, net.minecraft.world.item.Item vanilla) {
            int vet = b.persona().map(dev.aetherfall.lwe.sim.persona.Persona::veterancy).orElse(0);
            java.util.UUID who = b.personaId().orElse(b.getUUID());
            var size = WeaponPool.sizeFor(b, vet);
            // Veterano e Campeão com o Simply Swords instalado: arma dele, pela facção e pelo nível da vila.
            int tier = b.persona().flatMap(p -> b.sim().flatMap(s -> s.homeOf(p))).map(h -> h.tier().ordinal()).orElse(2);
            var ss = dev.aetherfall.lwe.compat.SimplySwordsCompat.weapon(b, m, size == WeaponPool.Size.LARGE, tier);
            if (ss != null) return ss;
            return WeaponPool.pick(who, size, m, vanilla);
        }

        static net.minecraft.world.item.Item sword(GearTier.Material m) {
            return switch (m) {
                case LEATHER -> net.minecraft.world.item.Items.STONE_SWORD;
                case CHAINMAIL, IRON -> net.minecraft.world.item.Items.IRON_SWORD;
                case DIAMOND -> net.minecraft.world.item.Items.DIAMOND_SWORD;
                case NETHERITE -> net.minecraft.world.item.Items.NETHERITE_SWORD;
            };
        }

        static net.minecraft.world.item.Item axe(GearTier.Material m) {
            return switch (m) {
                case LEATHER -> net.minecraft.world.item.Items.STONE_AXE;
                case CHAINMAIL, IRON -> net.minecraft.world.item.Items.IRON_AXE;
                case DIAMOND -> net.minecraft.world.item.Items.DIAMOND_AXE;
                case NETHERITE -> net.minecraft.world.item.Items.NETHERITE_AXE;
            };
        }

        static net.minecraft.world.item.Item armor(GearTier.Material m, net.minecraft.world.entity.EquipmentSlot slot) {
            int i = switch (slot) { case HEAD -> 0; case CHEST -> 1; case LEGS -> 2; default -> 3; };
            net.minecraft.world.item.Item[][] t = {
                    {net.minecraft.world.item.Items.LEATHER_HELMET, net.minecraft.world.item.Items.LEATHER_CHESTPLATE, net.minecraft.world.item.Items.LEATHER_LEGGINGS, net.minecraft.world.item.Items.LEATHER_BOOTS},
                    {net.minecraft.world.item.Items.CHAINMAIL_HELMET, net.minecraft.world.item.Items.CHAINMAIL_CHESTPLATE, net.minecraft.world.item.Items.CHAINMAIL_LEGGINGS, net.minecraft.world.item.Items.CHAINMAIL_BOOTS},
                    {net.minecraft.world.item.Items.IRON_HELMET, net.minecraft.world.item.Items.IRON_CHESTPLATE, net.minecraft.world.item.Items.IRON_LEGGINGS, net.minecraft.world.item.Items.IRON_BOOTS},
                    {net.minecraft.world.item.Items.DIAMOND_HELMET, net.minecraft.world.item.Items.DIAMOND_CHESTPLATE, net.minecraft.world.item.Items.DIAMOND_LEGGINGS, net.minecraft.world.item.Items.DIAMOND_BOOTS},
                    {net.minecraft.world.item.Items.NETHERITE_HELMET, net.minecraft.world.item.Items.NETHERITE_CHESTPLATE, net.minecraft.world.item.Items.NETHERITE_LEGGINGS, net.minecraft.world.item.Items.NETHERITE_BOOTS}};
            return t[m.ordinal()][i];
        }
    }

    private void add(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> a, double v) {
        var inst = getAttribute(a);
        if (inst != null && !inst.hasModifier(ARMS)) inst.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                ARMS, v, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
    }

    // ------------------------------------------------------------------ guarda: escudo, recuo e socorro

    /** Ferido demais: largou a luta e está voltando para perto dos seus até sarar (ver {@link GuardDuty#retreating}). */
    private boolean retreating;

    public boolean retreating() {
        // Goblin fugindo com o bando (combate tático) conta como recuo: não procura briga.
        return retreating || combat.fleeing(level().getGameTime());
    }

    /**
     * Entre um golpe e outro, quem tem escudo o levanta (bloqueio de verdade do Minecraft: o golpe de frente não
     * machuca). Baixa o escudo para bater de novo. Ninguém fica atrás do escudo para sempre: só no intervalo do golpe.
     */
    private void tickShield() {
        // Escudo de verdade (combate tático): levanta contra besta mirando, flecha vindo e golpe de perto; baixa para
        // contra-atacar; machado desliga por 5 s. Também cuida dos besteiros, do bando Goblin e do Ogro.
        standUpIfWalking();
        dev.aetherfall.lwe.combat.CombatBrain.tick(this);
    }

    /**
     * Recuo: muito ferido, larga a luta e se afasta (para o centro da vila, se estiver perto; senão para longe de quem
     * o feriu). Volta quando sarar. Tripulante no posto da nave não recua (não tem para onde ir).
     */
    private void tickRetreat() {
        boolean was = retreating;
        retreating = isFighter() && !onDuty() && GuardDuty.retreating(retreating, getHealth() / getMaxHealth());
        if (!retreating) return;
        if (!was) {
            dropTarget();
            if (isUsingItem()) stopUsingItem();
        }
        if (getTarget() != null) dropTarget();
        // Curativo enquanto recua (o guarda que só sarasse meio coração a cada 10 s ficaria fora da luta minutos).
        if (tickCount % 40 == 0 && getLastHurtByMobTimestamp() + 60 < tickCount) heal(1f);
        if (net.tslat.smartbrainlib.util.BrainUtils.hasMemory(this, net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET)) return;
        var home = persona().flatMap(p -> sim().flatMap(s -> s.homeOf(p)))
                .map(h -> new net.minecraft.world.phys.Vec3(h.center().x(), getY(), h.center().z()))
                .filter(c -> c.distanceToSqr(position()) < 64 * 64);
        LivingEntity hurter = getLastHurtByMob();
        net.minecraft.world.phys.Vec3 to = home.map(c -> {
            int x = (int) Math.floor(c.x) + getRandom().nextInt(7) - 3, z = (int) Math.floor(c.z) + getRandom().nextInt(7) - 3;
            if (!level().hasChunk(x >> 4, z >> 4)) return null;
            return new net.minecraft.world.phys.Vec3(x + 0.5,
                    level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
        }).orElse(null);
        if (to == null && hurter != null)
            to = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(this, 12, 6, hurter.position());
        if (to != null) walkExactlyTo(to, 1.2f);
    }

    /** Ticks seguidos dentro d'água sem motivo (ver {@link #tickLeaveWater}). */
    private int wetTicks;

    /**
     * Ninguém fica boiando (bug 18-2): quem está na água há mais de 3 segundos sem estar pescando, numa corda ou montado
     * vai para o chão seco mais perto (até 8 blocos). Roda uma vez por segundo.
     */
    /** Ticks seguidos na água sem conseguir sair (para o último recurso de {@link #tickLeaveWater}). */
    private int stuckWet;

    private void tickLeaveWater() {
        if (!isInWater() || fishing != null || onRope() || getVehicle() != null) {
            wetTicks = 0;
            stuckWet = 0;
            return;
        }
        stuckWet += 20; // chamado uma vez por segundo
        if ((wetTicks += 20) < 60 || getNavigation().isInProgress() && wetTicks < 200) return;
        net.minecraft.core.BlockPos here = blockPosition(), best = null;
        double bestD = Double.MAX_VALUE;
        for (net.minecraft.core.BlockPos q : net.minecraft.core.BlockPos.betweenClosed(here.offset(-8, -3, -8), here.offset(8, 3, 8))) {
            if (!level().hasChunkAt(q) || !level().getFluidState(q).isEmpty() || !level().getFluidState(q.above()).isEmpty()) continue;
            if (!level().getBlockState(q).getCollisionShape(level(), q).isEmpty()
                    || !level().getBlockState(q.above()).getCollisionShape(level(), q.above()).isEmpty()) continue;
            net.minecraft.core.BlockPos below = q.below();
            if (!level().getBlockState(below).isFaceSturdy(level(), below, net.minecraft.core.Direction.UP)) continue;
            double d = q.distSqr(here);
            if (d < bestD) {
                bestD = d;
                best = q.immutable();
            }
        }
        net.minecraft.world.phys.Vec3 shore = best != null ? net.minecraft.world.phys.Vec3.atBottomCenterOf(best)
                // Lago grande: a margem pode estar mais longe que 8 blocos (grupo de mineração boiando no pack).
                : level() instanceof net.minecraft.server.level.ServerLevel sl ? dev.aetherfall.lwe.life.VillageLeisure.nearestShore(sl, position(), 24) : null;
        if (shore != null) {
            // Pela memória do cérebro: o MoveToWalkTarget não apaga o caminho até a margem no tick seguinte.
            net.tslat.smartbrainlib.util.BrainUtils.setMemory(this, net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                    new net.minecraft.world.entity.ai.memory.WalkTarget(shore, 1.1f, 0));
            getNavigation().moveTo(shore.x, shore.y, shore.z, 1.1);
        }
        // Preso num lago cercado de barrancos (rodadas no pack, 2026-12-15): depois de 60 s sem sair e sem ninguém
        // vendo (ver Sight), sobe na margem, como o grupo de mineração faz. Com jogador vendo, continua nadando.
        if (stuckWet >= 1200 && level() instanceof net.minecraft.server.level.ServerLevel sl
                && dev.aetherfall.lwe.life.Sight.of(this).mayHop()) {
            net.minecraft.world.phys.Vec3 any = dev.aetherfall.lwe.life.VillageLeisure.nearestShore(sl, position(), 32);
            if (any != null) {
                getNavigation().stop();
                teleportTo(any.x, any.y, any.z);
                dev.aetherfall.lwe.LivingWorld.LOG.debug("Living World: {} saiu do lago preso para a margem em {}", getName().getString(), any);
            }
            stuckWet = 0;
        }
        if (wetTicks >= 200) wetTicks = 60;
    }

    /**
     * Aliado para o jogo: o Iron's Spells (e outros mods) não ferem aliados com magia de área. Quem é da mesma
     * facção é aliado.
     */
    @Override
    public boolean isAlliedTo(net.minecraft.world.entity.Entity other) {
        if (other instanceof CivilianBody c && c != this && !level().isClientSide && isAlly(c)) return true;
        return super.isAlliedTo(other);
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        // Fogo amigo: flecha ou golpe de alguém da mesma facção não machuca.
        if (!level().isClientSide && source.getEntity() instanceof CivilianBody other && other != this && isAlly(other)) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && !isFighter() && source.getEntity() instanceof LivingEntity attacker
                && attacker != this && isThreat(attacker)) callGuards(attacker);
        return hurt;
    }

    /**
     * Socorro: um morador que não luta foi atacado. Os dois guardas livres mais perto (até 32 blocos) largam a ronda e
     * vão atrás do agressor; os outros continuam onde estão. Só roda quando alguém apanha, nunca por tick.
     */
    void callGuards(LivingEntity attacker) {
        double r = GuardDuty.ALARM_RANGE;
        List<CivilianBody> guards = level().getEntitiesOfClass(CivilianBody.class, getBoundingBox().inflate(r, 8, r),
                g -> g != this && g.isAlive() && g.isFighter() && g.isAlly(this) && !g.onDuty() && !g.isLookout());
        if (guards.isEmpty()) return;
        double[] d = new double[guards.size()];
        boolean[] busy = new boolean[guards.size()];
        for (int i = 0; i < d.length; i++) {
            CivilianBody g = guards.get(i);
            d[i] = g.distanceToSqr(this);
            busy[i] = g.retreating() || (g.getTarget() != null && g.getTarget().isAlive());
        }
        for (int i : GuardDuty.responders(d, busy)) guards.get(i).engage(attacker);
    }

    /** Ataca {@code target} agora (socorro, ordem). */
    public void engage(LivingEntity target) {
        if (retreating || !isFighter()) return;
        setTarget(target);
        net.tslat.smartbrainlib.util.BrainUtils.setMemory(this, net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET, target);
    }

    // ------------------------------------------------------------------ SmartBrainLib

    @Override
    protected Brain.Provider<?> brainProvider() {
        return new SmartBrainProvider<>(this);
    }

    @Override
    protected void customServerAiStep() {
        // Mudou de profissão e o corpo é outro (virou guarda ou Campeão): troca de corpo fora de luta.
        if (tickCount % 100 == 50 && getTarget() == null && !onDuty() && level() instanceof net.minecraft.server.level.ServerLevel sl) {
            LweServer.get().flatMap(LweServer::embodiment).ifPresent(m -> m.rebodyIfNeeded(sl, this));
            if (isRemoved()) return;
        }
        // Arma e armadura já no primeiro tick: ninguém aparece desarmado e se arma 2 s depois.
        if (tickCount % 40 == 0 || tickCount == 1) refreshArms();
        if (tickCount % 10 == 0) tickRetreat();
        if (handWork != null && (getTarget() != null || !handWork.tick(this))) {
            if (getTarget() != null) stopHandWork(); else handWork = null;
        }
        tickShield();
        if (tickCount % 20 == 0) tickLeaveWater();
        if (tickCount % 20 == 7) tickUnstuck();
        if (tickCount % 100 == 33) tickGreet();
        // Ninguém fica parado no ar: sem posto, sem escalada e fora da corda, o corpo tem peso (o "sem gravidade" fica
        // salvo no corpo e sobrevivia a reinícios, deixando tripulante flutuando longe da nave).
        if (tickCount % 20 == 5 && isNoGravity() && dutyPost == null && climbTarget == null && !onRope()) {
            setNoGravity(false);
            noPhysics = false;
        }
        if (level() instanceof net.minecraft.server.level.ServerLevel sl) LookoutArcher.tick(this, sl);
        if (level() instanceof net.minecraft.server.level.ServerLevel sl && dev.aetherfall.lwe.magic.MageCombat.isMage(this))
            sim().ifPresent(w -> dev.aetherfall.lwe.magic.MageCombat.tick(this, sl, w));
        if (fishing != null && tickCount % 5 == 0 && level() instanceof net.minecraft.server.level.ServerLevel sl)
            dev.aetherfall.lwe.gather.Fisher.tick(this, sl, sl.getGameTime());
        // Alvo velho ou de quem não luta: o aviso de um aliado ("estão me atacando") punha um alvo em todos, até em
        // quem não luta; ele ficava parado olhando o zumbi para sempre (vilarejo de teste 9: mineiros parados dias).
        if (tickCount % 10 == 0 && getTarget() != null && staleTarget(getTarget())) dropTarget();
        // Fora de luta, sara meio coração a cada 10 segundos (o mob comum não sara sozinho).
        if (tickCount % 200 == 0 && getHealth() < getMaxHealth() && getLastHurtByMobTimestamp() + 200 < tickCount
                && getTarget() == null) heal(1f);
        if (tickCount % 100 == 7 && level() instanceof net.minecraft.server.level.ServerLevel sl) {
            dev.aetherfall.lwe.life.IdleWatch.sample(this, sl.getGameTime());
            // Preso numa caverna embaixo da vila ou em cima de uma copa: confere aqui, porque quem dorme ou come não
            // passa pela rotina (teste no pack, 2026-12-16).
            sim().ifPresent(w -> persona().ifPresent(p -> dev.aetherfall.lwe.entity.ai.RoutineStep.rescue(this, sl, w, p, sl.getGameTime())));
            boolean child = sim().flatMap(w -> persona().map(p -> w.life().isChild(p, sl.getGameTime()))).orElse(false);
            if (child != isChild()) entityData.set(CHILD, child);
        }
        if (dutyPost != null) {
            wakeIfNeeded();
            tickDuty();
            return;
        }
        tickBrain(this);
        // O cérebro pode ter mandado andar agora (fuga, caminho novo): levanta antes de o corpo se mexer neste tick
        // (ninguém anda sentado nem desliza deitado).
        standUpIfWalking();
    }

    // ------------------------------------------------------------------ posto (tripulação de nave)

    /** Posto de serviço no mundo (de pé na frente do timão, no convés): a rotina da aldeia fica parada. */
    @javax.annotation.Nullable private net.minecraft.world.phys.Vec3 dutyPost;
    @javax.annotation.Nullable private net.minecraft.world.phys.Vec3 dutyLook;

    /** O controle da nave atualiza o posto a cada poucos ticks (a nave anda); nulo devolve o NPC à rotina. */
    public void setDuty(@javax.annotation.Nullable net.minecraft.world.phys.Vec3 post, @javax.annotation.Nullable net.minecraft.world.phys.Vec3 look) {
        // Posto novo (não só a nave andando um pouco): recomeça a contagem de "preso no caminho".
        if (post == null || dutyPost == null || post.distanceToSqr(dutyPost) > 2.25) endSqueeze();
        this.dutyPost = post;
        this.dutyLook = look;
        this.dutyWalk = false;
        // Posto no convés: fica preso à nave e acompanha ela a cada tick (ver ShipFrame).
        this.dutyFrame = post == null ? null : dev.aetherfall.lwe.ship.aero.ShipFrame.capture(this, post);
        if (post != null) setActivity(Activity.WORK);
        else {
            // Sem posto (caiu da nave, foi dispensado): solta qualquer escalada e volta a ter peso. Quem estava se
            // espremendo pelo convés ou subindo para consertar ficava sem gravidade e flutuava no ar quando a nave
            // sumia de baixo dele (nave virando rápido ou servidor atrasado).
            if (climbTarget != null) setClimb(null);
            catching = false;
            clinging = false;
            noPhysics = false;
            setNoGravity(false);
        }
    }

    /**
     * Posto em terra firme (trabalho fora da nave): vai até lá andando pelo caminho, como na rotina da aldeia,
     * em vez da linha reta do convés, que se espremia e atravessava o morro quando o caminho reto batia no terreno.
     */
    public void setDutyWalk(net.minecraft.world.phys.Vec3 post, @javax.annotation.Nullable net.minecraft.world.phys.Vec3 look) {
        boolean same = dutyWalk && dutyPost != null && post.distanceToSqr(dutyPost) < 0.25;
        setDuty(post, look);
        dutyWalk = true;
        dutyFrame = null; // em terra firme
        if (!same) dutyPathAt = -1000;
    }

    private boolean dutyWalk;
    private int dutyPathAt;
    /** O posto preso à nave (ShipFrame), ou nulo. */
    @javax.annotation.Nullable private Object dutyFrame;

    // ------------------------------------------------------------------ convívio e desvio (A12, A14)

    private Vec3 stuckFrom;
    private int stuckFor;
    private long greetedAt = -100000;

    /**
     * Preso empurrando outro NPC (fila na porta, dois no mesmo ponto): depois de 2 s quase parado com caminho a fazer
     * e alguém colado, dá um passo para o lado e refaz o caminho.
     */
    private void tickUnstuck() {
        if (getNavigation().isDone() || onDuty() || getTarget() != null) { stuckFrom = null; stuckFor = 0; return; }
        Vec3 now = position();
        if (stuckFrom != null && stuckFrom.distanceToSqr(now) < 0.04) stuckFor++;
        else { stuckFrom = now; stuckFor = 0; }
        if (stuckFor < 2) return;
        var others = level().getEntitiesOfClass(CivilianBody.class, getBoundingBox().inflate(0.6), o -> o != this && o.isAlive());
        if (others.isEmpty()) return;
        CivilianBody o = others.get(0);
        Vec3 away = now.subtract(o.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-4) away = new Vec3(getRandom().nextDouble() - 0.5, 0, getRandom().nextDouble() - 0.5);
        Vec3 side = new Vec3(-away.z, 0, away.x).normalize().scale(getRandom().nextBoolean() ? 1.2 : -1.2);
        var path = getNavigation().getPath();
        var dest = path == null ? null : path.getTarget();
        setDeltaMovement(getDeltaMovement().add(side.x * 0.25, 0, side.z * 0.25));
        if (dest != null) getNavigation().moveTo(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5, 0.8);
        stuckFor = 0;
    }

    private static final String[] GREETINGS = {
            "Bom dia!", "Como vai o trabalho?", "Viu a casa nova?", "Precisa de ajuda com isso?", "Que calor hoje.",
            "O estoque está enchendo.", "Cuidado com os monstros à noite.", "Depois a gente conversa.", "Já comeu?",
            "Tá ficando bonita a vila."};
    private static final String[] REPLIES = {
            "Tudo certo!", "Indo bem.", "Vi sim, ficou boa.", "Pode deixar, eu dou conta.", "Nem me fale.",
            "Ainda bem.", "Pode deixar.", "Combinado.", "Mais tarde.", "Verdade!"};

    /**
     * Dois moradores que se cruzam param um instante, se olham e trocam uma frase curta (balão), sem largar o
     * trabalho por muito tempo. No máximo uma vez a cada 2 min por NPC.
     */
    private void tickGreet() {
        if (!(level() instanceof net.minecraft.server.level.ServerLevel sl) || getTarget() != null || onDuty() || handWork != null) return;
        if (sl.getGameTime() - greetedAt < 2400 || getRandom().nextInt(4) != 0) return;
        var near = sl.getEntitiesOfClass(CivilianBody.class, getBoundingBox().inflate(4, 1, 4),
                o -> o != this && o.isAlive() && o.isAlly(this) && o.getTarget() == null && !o.onDuty() && o.handWork == null
                        && sl.getGameTime() - o.greetedAt >= 2400);
        if (near.isEmpty()) return;
        CivilianBody o = near.get(0);
        greetedAt = o.greetedAt = sl.getGameTime();
        int i = getRandom().nextInt(GREETINGS.length);
        getNavigation().stop();
        o.getNavigation().stop();
        getLookControl().setLookAt(o, 30, 30);
        o.getLookControl().setLookAt(this, 30, 30);
        dev.aetherfall.lwe.talk.Bubble.say(this, GREETINGS[i], 3);
        dev.aetherfall.lwe.talk.Bubble.later(o, REPLIES[i], 3, 40);
    }

    public boolean onDuty() {
        return dutyPost != null;
    }

    /** Distância (ao quadrado, só no plano) até o posto. */
    public double distanceToPostSqr() {
        if (dutyPost == null) return Double.MAX_VALUE;
        double dx = getX() - dutyPost.x, dz = getZ() - dutyPost.z;
        return dx * dx + dz * dz;
    }

    /** Subindo pela nave (corda/escada imaginária) até um ponto: sem gravidade e sem colisão, devagar. */
    @javax.annotation.Nullable private net.minecraft.world.phys.Vec3 climbTarget;
    /** Velocidade de escalada em blocos por tick. */
    private static final double CLIMB_SPEED = 0.12;

    /**
     * Tripulante de convés (o {@link dev.aetherfall.lwe.ship.aero.ShipCrew} renova isto enquanto cuida dele): se
     * escorregar da nave, se agarra e sobe de volta ao posto, em vez de cair até o chão.
     */
    private int keepAboardUntil, catchStart, lastCatchEnd = -1000;
    private boolean catching;
    /**
     * Voltou ao posto e escorregou de novo logo em seguida (o posto não tem chão firme: portinhola aberta, beirada
     * que o Sable perdeu): em vez de cair em laço, fica segurando na amurada, no posto, até sair de lá.
     */
    private boolean clinging;
    /** Subida de quem escorregou: mais rápida que a da corda, para alcançar a nave andando. */
    private static final double CATCH_SPEED = 0.45;

    public void keepAboard() {
        keepAboardUntil = tickCount + 20;
    }

    /** Acabou de largar a corda (ou a nave): o primeiro pouso não machuca, mesmo se a nave balançou. */
    private boolean softLanding;

    @Override
    public boolean causeFallDamage(float distance, float multiplier, net.minecraft.world.damagesource.DamageSource source) {
        if (softLanding) {
            softLanding = false;
            return false;
        }
        return super.causeFallDamage(distance, multiplier, source);
    }

    /** Liga a escalada até {@code target} (posição dos pés no mundo); nulo volta a andar normalmente. */
    public void setClimb(@javax.annotation.Nullable net.minecraft.world.phys.Vec3 target) {
        if (target == null && climbTarget != null) softLanding = true;
        catching = false; // a corda (ou quem chamou) assume a escalada
        clinging = false;
        this.climbTarget = target;
        if (target == null) setOnRope(null);
        if (target == null && isNoGravity()) {
            setNoGravity(false);
            noPhysics = false;
        }
    }

    /** Agarrado na corda: pose de escalada e o corpo virado para {@code facing} (a corda). Nulo larga. */
    public void setOnRope(@javax.annotation.Nullable net.minecraft.world.phys.Vec3 facing) {
        entityData.set(ON_ROPE, facing != null);
        ropeFacing = facing;
    }

    public boolean onRope() {
        return entityData.get(ON_ROPE);
    }

    @javax.annotation.Nullable private net.minecraft.world.phys.Vec3 ropeFacing;

    /** Ficou em terra embaixo da nave sem corda (o servidor reiniciou no meio da ancoragem): sobe de volta ao posto. */
    public void climbBack() {
        if (catching || climbTarget != null) return;
        catching = true;
        catchStart = tickCount;
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} ficou em terra e subiu de volta para a nave", getName().getString());
    }

    /** Escorregou e está subindo de volta ao posto (a rede de segurança): ninguém mais mexe na escalada. */
    public boolean catching() {
        return catching;
    }

    /** Segurando na amurada no posto (sem chão firme embaixo): está no lugar, só não solta. */
    public boolean clinging() {
        return clinging;
    }

    public boolean climbing() {
        return climbTarget != null;
    }

    /** Distância (ao quadrado, em 3D) até o ponto de escalada. */
    public double distanceToClimbSqr() {
        return climbTarget == null ? Double.MAX_VALUE : position().distanceToSqr(climbTarget);
    }

    private void tickDuty() {
        if (dutyFrame != null && dutyPost != null) {
            net.minecraft.world.phys.Vec3 now = dev.aetherfall.lwe.ship.aero.ShipFrame.world(dutyFrame);
            if (now != null) dutyPost = now;
        }
        // Perto (até 2 blocos) ou quando a navegação acha que já chegou: o último trecho é reto, até o ponto exato.
        double dWalk = dutyPost == null ? 0 : distanceToPostSqr();
        if (dutyWalk && climbTarget == null && !catching && dutyPost != null && dWalk > 1.0
                && !(dWalk < 4.0 && getNavigation().isDone() && tickCount - dutyPathAt > 5)) {
            // Longe do posto em terra: caminho de verdade (recalculado a cada 2 s), nunca atravessando blocos.
            endSqueeze();
            if (tickCount - dutyPathAt > 40 || getNavigation().isDone()) {
                dutyPathAt = tickCount;
                getNavigation().moveTo(dutyPost.x, dutyPost.y, dutyPost.z, 0.7);
            }
            if (dutyLook != null && getNavigation().isDone()) getLookControl().setLookAt(dutyLook.x, dutyLook.y, dutyLook.z);
            return;
        }
        getNavigation().stop();
        // Sem rede de segurança (pedido do dono, 2026-12-13): quem escorrega da nave cai de verdade e fica em terra.
        if (catching) {
            if (dutyPost == null || tickCount - catchStart > 600 || clinging && tickCount >= keepAboardUntil) {
                catching = false;
                setClimb(null);
                lastCatchEnd = tickCount;
            } else {
                climbTarget = dutyPost;
                if (position().distanceToSqr(dutyPost) < 0.09) {
                    if (clinging || tickCount - lastCatchEnd < 80) {
                        if (!clinging) dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} escorregou de novo; fica segurando na amurada", getName().getString());
                        clinging = true;
                        catchStart = tickCount;
                    } else {
                        catching = false;
                        setClimb(null);
                        lastCatchEnd = tickCount;
                    }
                }
            }
        }
        if (climbTarget != null) {
            setNoGravity(true);
            noPhysics = true;
            fallDistance = 0;
            setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            net.minecraft.world.phys.Vec3 d = climbTarget.subtract(position());
            double len = d.length();
            if (len > 0.02) {
                net.minecraft.world.phys.Vec3 step = d.scale(Math.min(catching ? CATCH_SPEED : CLIMB_SPEED, len) / len);
                setPos(getX() + step.x, getY() + step.y, getZ() + step.z);
            }
            if (ropeFacing != null) {
                double fx = ropeFacing.x - getX(), fz = ropeFacing.z - getZ();
                if (fx * fx + fz * fz > 1e-4) {
                    float yaw = (float) Math.toDegrees(Math.atan2(-fx, fz));
                    setYRot(yaw);
                    yBodyRot = yaw;
                    yHeadRot = yaw;
                }
                return;
            }
            if (dutyLook != null) getLookControl().setLookAt(dutyLook.x, dutyLook.y, dutyLook.z);
            return;
        }
        double d2 = distanceToPostSqr();
        // Bem embaixo (ou em cima) do posto não é "chegou": ficou para trás no chão, embaixo da nave.
        if (Math.abs(getY() - dutyPost.y) > 2.5) d2 = Math.max(d2, 4.0);
        // Até 1,5 bloco do posto não "anda" até ele: o andar normal vira o corpo para o alvo a cada passo, e numa nave
        // virando o posto escorrega uns centímetros em volta de quem está nele — o capitão ficava girando sem parar.
        if (d2 > 2.25 || d2 > 0.09 && dutySqueeze) {
            // Num convés apertado o caminho reto pode estar tampado (barril, motor, canhão). Se não chega mais
            // perto em 2 s, se espreme e passa de uma vez para o posto.
            if (d2 < dutyBest - 0.05) {
                dutyBest = d2;
                dutyStuck = 0;
            } else {
                ++dutyStuck; // preso: fica parado (sem atravessar blocos); quem mandou escolhe outro caminho
            }
            if (dutySqueeze) {
                // Se espreme até o posto andando devagar, atravessando o que tampa o caminho (sem sumir e
                // aparecer em outro lugar). Chegando, volta a ter física e a nave continua carregando ele.
                noPhysics = true;
                setNoGravity(true);
                fallDistance = 0;
                setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                net.minecraft.world.phys.Vec3 d = dutyPost.subtract(position());
                double len = d.length();
                if (len > 0.02) {
                    net.minecraft.world.phys.Vec3 step = d.scale(Math.min(0.1, len) / len);
                    setPos(getX() + step.x, getY() + step.y, getZ() + step.z);
                    if (step.x * step.x + step.z * step.z > 1e-6) {
                        float yaw = (float) Math.toDegrees(Math.atan2(-step.x, step.z));
                        setYRot(yaw);
                        yBodyRot = yaw;
                    }
                }
            } else {
                getMoveControl().setWantedPosition(dutyPost.x, dutyPost.y, dutyPost.z, 0.7);
            }
        } else {
            endSqueeze();
            setZza(0);
            setXxa(0);
            // Ajuste fino: chega no ponto exato de lado, sem virar o corpo, respeitando colisão (rápido o bastante
            // para acompanhar a nave virando).
            // Só com o pé no chão e no passo de quem anda (como o jogador): sem chão embaixo, cai.
            if (d2 > 0.0025 && onGround()) {
                double len = Math.sqrt(d2), k = Math.min(len < 0.5 ? 0.12 : 0.2, len) / len;
                move(net.minecraft.world.entity.MoverType.SELF,
                        new net.minecraft.world.phys.Vec3((dutyPost.x - getX()) * k, 0, (dutyPost.z - getZ()) * k));
            }
            // Para o andar normal DEPOIS do ajuste: o controle de andar guarda o último alvo e, com o corpo já deslocado,
            // virava ele até 90° por tick na direção de onde estava (o capitão girando no timão).
            getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
            // No posto, o corpo inteiro vira (devagar) para onde ele trabalha: no timão, de frente para o volante.
            if (dutyLook != null) {
                double fx = dutyLook.x - getX(), fz = dutyLook.z - getZ();
                if (fx * fx + fz * fz > 1e-4) {
                    float want = (float) Math.toDegrees(Math.atan2(-fx, fz));
                    float yaw = net.minecraft.util.Mth.wrapDegrees(net.minecraft.util.Mth.approachDegrees(yBodyRot, want, 8f));
                    setYRot(yaw);
                    yBodyRot = yaw;
                }
            }
        }
        if (dutyLook != null) getLookControl().setLookAt(dutyLook.x, dutyLook.y, dutyLook.z);
    }

    private double dutyBest = Double.MAX_VALUE;
    private int dutyStuck;
    private boolean dutySqueeze;

    private void endSqueeze() {
        if (dutySqueeze && climbTarget == null) {
            noPhysics = false;
            setNoGravity(false);
        }
        dutyBest = Double.MAX_VALUE;
        dutyStuck = 0;
        dutySqueeze = false;
    }

    /** O jogador está a até 3 blocos, olhando para este NPC, e o NPC não está num trabalho com posto. */
    static boolean noticesPlayer(CivilianBody self, net.minecraft.world.entity.player.Player player) {
        if (player.isSpectator() || self.distanceToSqr(player) > 9) return false;
        if (self.dutyLook != null || self.isUsingItem()) return false;
        net.minecraft.world.phys.Vec3 to = self.getEyePosition().subtract(player.getEyePosition()).normalize();
        return player.getViewVector(1f).dot(to) > 0.9;
    }

    @Override
    public List<? extends ExtendedSensor<? extends CivilianBody>> getSensors() {
        return List.of(
                // Varreduras espaçadas: um corpo não precisa olhar em volta a cada tick.
                new NearbyLivingEntitySensor<CivilianBody>().setRadius(16, 6).setScanRate(e -> 20),
                new NearbyPlayersSensor<CivilianBody>().setRadius(10).setScanRate(e -> 40),
                new HurtBySensor<CivilianBody>());
    }

    @Override
    public BrainActivityGroup<? extends CivilianBody> getCoreTasks() {
        return BrainActivityGroup.coreTasks(
                new FloatToSurfaceOfFluid<>(),
                new LookAtTarget<>(),
                new MoveToWalkTarget<>());
    }

    @Override
    public BrainActivityGroup<? extends CivilianBody> getIdleTasks() {
        return BrainActivityGroup.idleTasks(
                new FirstApplicableBehaviour<CivilianBody>(
                        // Creeper perto: todos fogem, até o guarda. Fora isso, quem é armado defende e quem
                        // não é foge (ver FleeDanger).
                        new FleeDanger(),
                        new TargetOrRetaliate<CivilianBody>()
                                .attackablePredicate(e -> isThreat(e) && !(e instanceof net.minecraft.world.entity.monster.Creeper))
                                .isAllyIf((self, other) -> other instanceof CivilianBody c && self.isAlly(c))
                                .alertAlliesWhen((self, attacker) -> true)
                                .startCondition(b -> b.isFighter() && !b.retreating() && !b.isLookout()),
                        // A rotina vem antes: perto do jogador o NPC continua trabalhando (antes, com um jogador a
                        // 6 blocos, olhar para ele ganhava da rotina e a vila parava para encarar quem assistia).
                        new RoutineStep(),
                        // Só olha para o jogador quando ele está bem perto E olhando para o NPC (como gente que
                        // percebe que alguém a encara), e nunca no meio de um trabalho com posto.
                        new SetPlayerLookTarget<CivilianBody>().lookPredicate(CivilianBody::noticesPlayer)
                                .cooldownForBetween(200, 400)));
    }

    @Override
    public BrainActivityGroup<? extends CivilianBody> getFightTasks() {
        return BrainActivityGroup.fightTasks(
                new InvalidateAttackTarget<CivilianBody>().invalidateIf((self, target) -> !target.isAlive() || self.distanceToSqr(target)
                        > (dev.aetherfall.lwe.combat.CombatBrain.inBattle(self) ? 70 * 70 : dev.aetherfall.lwe.combat.CombatRoles.ranged(self) ? 34 * 34 : 24 * 24)),
                // O mago não corre para bater: fica a meia distância e lança magia (MageCombat).
                // Combate tático: quem está em formação, o besteiro e o Goblin no enxame andam pelo TacticalMove.
                new dev.aetherfall.lwe.combat.TacticalMove(),
                new SetWalkTargetToAttackTarget<CivilianBody>().speedMod((self, target) -> 1.15f)
                        .startCondition(b -> !dev.aetherfall.lwe.magic.MageCombat.isMage(b) && !dev.aetherfall.lwe.combat.CombatBrain.movesOnItsOwn(b)),
                new AnimatableMeleeAttack<CivilianBody>(6).startCondition(b -> !dev.aetherfall.lwe.magic.MageCombat.isMage(b)
                        && !dev.aetherfall.lwe.combat.CombatRoles.ranged(b)).whenStarting(e -> {
                    dev.aetherfall.lwe.combat.ShieldReflex.onStrike(e); // ninguém golpeia de escudo levantado
                    e.triggerAnim("action", "attack");
                    e.swing(net.minecraft.world.InteractionHand.MAIN_HAND); // golpe do braço no corpo de jogador
                }));
    }

    /**
     * Monstros instintivos são ameaça para todas as sociedades (regra 12). Um NPC de outra facção é ameaça quando
     * as civilizações das duas facções estão hostis ou em guerra (diplomacia da simulação).
     */
    public boolean isThreat(LivingEntity e) {
        if (!e.isAlive()) return false;
        if (e instanceof CivilianBody other) return hostileTo(other);
        // Ogro nunca ataca bicho de estimação de jogador (pedido do dono, item 13.4), nem quando ele morde.
        if (e instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame() && dev.aetherfall.lwe.culture.OgreLife.isOgre(this)) return false;
        // Golem do Aether Golems: inimigo se quem o despertou é de facção inimiga (combate tático).
        if (dev.aetherfall.lwe.combat.GolemSupport.isGolem(e)) return dev.aetherfall.lwe.combat.GolemSupport.hostile(this, e);
        // Feras do Ice and Fire: dragão e serpente são "animais" no jogo; acordados e soltos, são perigo para todos.
        if (dev.aetherfall.lwe.beast.Beasts.family(e).isPresent()) return dev.aetherfall.lwe.beast.Beasts.isThreat(e);
        // Neutro (Enderman, Piglin zumbificado...) só é ameaça quando está bravo: provocar um Enderman
        // matava os moradores.
        if (e instanceof net.minecraft.world.entity.NeutralMob n && !n.isAngry()) return false;
        return e instanceof Enemy;
    }

    /** As civilizações das duas facções estão hostis ou em guerra. Sem facção, ninguém é inimigo de ninguém. */
    public boolean hostileTo(CivilianBody other) {
        if (level().isClientSide) return false;
        Optional<Persona> me = persona(), them = other.persona();
        if (me.isEmpty() || them.isEmpty() || me.get().faction().isEmpty() || them.get().faction().isEmpty()) return false;
        if (me.get().faction().equals(them.get().faction())) return false;
        var sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim);
        if (sim.isEmpty()) return false;
        var defs = sim.get().definitions();
        var civA = defs.faction(me.get().faction().get()).flatMap(f -> f.civilization());
        var civB = defs.faction(them.get().faction().get()).flatMap(f -> f.civilization());
        if (civA.isEmpty() || civB.isEmpty()) return false;
        return sim.get().diplomacy().get(civA.get(), civB.get(), defs).status().isHostile();
    }

    public boolean isAlly(CivilianBody other) {
        Optional<Persona> me = persona(), them = other.persona();
        return me.isPresent() && them.isPresent() && me.get().faction().isPresent()
                && me.get().faction().equals(them.get().faction());
    }

    // ------------------------------------------------------------------ GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 5, state -> {
            if (onRope()) return state.setAndContinue(CLIMB);
            // Dorme só deitado numa cama de verdade: o corpo inteiro deita (como o jogador), com a pose parada. A animação
            // "sleep" (cochilar sentado no chão) não é mais usada: qualquer parada de noite virava "sentar no chão".
            if (isSleeping()) return state.setAndContinue(IDLE);
            // Sentado no banco: come sentado também.
            if (hands() == HANDS_SIT && !state.isMoving()) return state.setAndContinue(isEating() ? SIT_EAT : SIT);
            if (isEating()) return state.setAndContinue(EAT);
            // No timão a nave carrega o capitão (o corpo "anda" com ela): a pose de segurar vem antes da de andar.
            if (hands() == HANDS_HELM) return state.setAndContinue(HELM);
            if (state.isMoving()) {
                return state.setAndContinue(getDeltaMovement().horizontalDistanceSqr() > 0.012 ? RUN : WALK);
            }
            if (hands() == HANDS_TALK) return state.setAndContinue(TALK);
            if (hands() == HANDS_PLAY) return state.setAndContinue(PLAY);
            if (hands() == HANDS_DANCE) return state.setAndContinue(DANCE);
            if (hands() == HANDS_CLAP) return state.setAndContinue(CLAP);
            if (hands() == HANDS_LAUGH) return state.setAndContinue(LAUGH);
            if (hands() == HANDS_SPEAR) return state.setAndContinue(SPEAR);
            // Nada de martelar no ar: a única pose de trabalho em laço é girar uma manivela que está girando.
            if (hands() == HANDS_CRANK) return state.setAndContinue(CRANK);
            if (hands() == HANDS_FISH) return state.setAndContinue(FISH);
            return state.setAndContinue(IDLE);
        }));
        controllers.add(new AnimationController<>(this, "action", 0, state -> PlayState.STOP)
                .triggerableAnim("attack", ATTACK));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }
}
