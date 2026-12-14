package dev.aetherfall.golems.spell;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.net.LevitateAura;
import dev.aetherfall.golems.physics.GolemMath;
import dev.aetherfall.golems.physics.SablePhysics;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellAnimations;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.api.util.AnimationHolder;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Levitação: telecinese. Aponte para qualquer coisa que tenha física (um corpo de blocos do Sable, um pedaço de golem
 * decepado, um bicho, um item no chão) e <b>segure</b> o botão: a coisa sobe envolta numa aura azul elétrica e fica
 * presa na mira, na mesma distância em que foi pega.
 * <ul>
 *   <li><b>Mover</b>: vire a mira e ela acompanha (e gira junto com você, como se estivesse na sua mão).</li>
 *   <li><b>Girar</b>: segure <b>Shift</b>: a coisa para onde está e o movimento da mira passa a girá-la.</li>
 *   <li><b>Soltar / arremessar</b>: solte o botão. Ela sai com o embalo que tinha: solte parado e ela cai; dê um
 *   tranco com a mira e solte e ela voa longe, ferindo quem estiver no caminho.</li>
 * </ul>
 * O peso que dá para erguer cresce com o nível; coisas pesadas sobem devagar, demoram a acelerar e gastam mais mana.
 * Golens vivos são grandes demais e resistem (só os pedaços decepados podem ser erguidos).
 */
public class LevitateSpell extends AbstractSpell {
    private static final ResourceLocation ID = AetherGolems.id("levitate");
    public static final String SPELL_ID = ID.toString();
    private static final double RANGE = 32.0;

    private final DefaultConfig config = new DefaultConfig()
            .setMinRarity(SpellRarity.COMMON)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE)
            .setMaxLevel(5)
            .setCooldownSeconds(1.0)
            .build();

    public LevitateSpell() {
        // custo de cada meio segundo segurando (mais um extra pelo peso, cobrado em onCast)
        this.baseManaCost = 3;
        this.manaCostPerLevel = 1;
        this.baseSpellPower = 4;
        this.spellPowerPerLevel = 2;
        this.castTime = 20 * 30;
    }

    @Override
    public ResourceLocation getSpellResource() { return ID; }

    @Override
    public DefaultConfig getDefaultConfig() { return config; }

    @Override
    public CastType getCastType() { return CastType.CONTINUOUS; }

    @Override
    public Optional<SoundEvent> getCastStartSound() { return Optional.empty(); }

    @Override
    public Optional<SoundEvent> getCastFinishSound() { return Optional.empty(); }

    /** Braço esticado apontando o cajado (ou a mão) para a coisa erguida, como no Zoltraak. */
    @Override
    public AnimationHolder getCastStartAnimation() { return SpellAnimations.ONE_HANDED_RAY_CHARGE; }

    @Override
    public AnimationHolder getCastFinishAnimation() { return AnimationHolder.none(); }

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(Component.translatable("ui.aethergolems.levitate_weight", (int) Math.round(maxBlocks(spellLevel))),
                Component.translatable("ui.aethergolems.levitate_range", (int) RANGE));
    }

    /** Quantos blocos (de peso de pedra) dá para erguer: 8 no nível 1, ~300 no nível 5. */
    public static double maxBlocks(int spellLevel) {
        return 8 * Math.pow(spellLevel, 2.25);
    }

    /** Massa de um bloco de pedra no Sable (medida uma vez; o Sable dá massa por bloco conforme o material). */
    private static double stoneMass = -1;

    private static double blocksOf(double mass) {
        return stoneMass > 0 ? mass / stoneMass : mass;
    }

    // ---------------------------------------------------------------- o que está sendo segurado

    private static final class Hold {
        @Nullable UUID body;
        int entity = -1;
        double dist, size, weight; // size: meia-diagonal da caixa; weight: em blocos de pedra
        final Quaterniond orient = new Quaterniond();
        float lastYaw, lastPitch;
        Vec3 anchor;
        boolean rotating;
        /** Parte de um golem: pin = travada onde foi pega (golem grande); lift = o golem inteiro sobe junto (pequeno). */
        @Nullable GolemCoreEntity golem;
        boolean lift;
        Vec3 pin;
        @Nullable Vector3d lastPart;
        int escape; // ticks até o golem grande conseguir se soltar
        int ticks;
    }

    private static final Map<UUID, Hold> HOLDS = new HashMap<>();

    /** Coisas arremessadas, que ainda ferem quem atravessarem (corpo ou criatura, por alguns segundos). */
    private static final class Thrown {
        final @Nullable UUID body; final int entity; final UUID caster; final double weight; final float power;
        final Set<Integer> hit = new HashSet<>();
        int ticks;
        Thrown(@Nullable UUID body, int entity, UUID caster, double weight, float power) {
            this.body = body; this.entity = entity; this.caster = caster; this.weight = weight; this.power = power;
        }
    }

    private static final List<Thrown> THROWN = new ArrayList<>();

    public static boolean isHolding(LivingEntity e) { return HOLDS.containsKey(e.getUUID()); }

    // ---------------------------------------------------------------- pegar

    private record Target(@Nullable ServerSubLevel body, @Nullable Entity entity, double dist) {}

    /** O que está na mira: o corpo físico de blocos ou a criatura mais perto (até {@link #RANGE}). */
    private static @Nullable Target aim(ServerLevel level, LivingEntity caster) {
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getLookAngle();
        Vec3 end = eye.add(look.scale(RANGE));
        // o Sable estende o clip do mundo: ele também acerta os blocos dos corpos físicos (no plot deles)
        BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        double blockDist = bh.getType() == HitResult.Type.MISS ? RANGE : bh.getLocation().distanceTo(eye);
        ServerSubLevel body = null;
        if (bh.getType() == HitResult.Type.BLOCK && SablePhysics.isInPlotGrid(level, bh.getBlockPos())) {
            if (SableCompanion.INSTANCE.getContaining(level, bh.getBlockPos()) instanceof ServerSubLevel s && !s.isRemoved()) {
                body = s;
                // o ponto do acerto pode vir em coordenadas do plot: a distância conta até o centro do corpo
                blockDist = Math.min(blockDist, new Vec3(s.logicalPose().position().x(), s.logicalPose().position().y(),
                        s.logicalPose().position().z()).distanceTo(eye));
            }
        }
        Vec3 stop = eye.add(look.scale(blockDist));
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, caster, eye, stop,
                new AABB(eye, stop).inflate(1.5), e -> canLift(caster, e), 0.4f);
        if (eh != null) return new Target(null, eh.getEntity(), eh.getLocation().distanceTo(eye));
        if (body != null) return new Target(body, null, blockDist);
        return null;
    }

    private static boolean canLift(LivingEntity caster, Entity e) {
        if (e == caster || !e.isAlive() || e.isSpectator() || e instanceof GolemCoreEntity) return false;
        if (e instanceof Player) return false; // nada de erguer outros jogadores
        if (e.isPassengerOfSameVehicle(caster) || caster.isPassengerOfSameVehicle(e)) return false;
        if (e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)) return false;
        return true;
    }

    /** O golem vivo de quem este corpo é parte (ou null). */
    private static @Nullable GolemCoreEntity golemOf(ServerLevel level, LivingEntity caster, ServerSubLevel body) {
        for (GolemCoreEntity g : level.getEntitiesOfClass(GolemCoreEntity.class, caster.getBoundingBox().inflate(96))) {
            if (g.getBody() != null && g.getBody().ownsSubLevel(body.getUniqueId())) return g;
        }
        return null;
    }

    private static double entityWeight(Entity e) {
        AABB b = e.getBoundingBox();
        return Math.max(0.3, b.getXsize() * b.getYsize() * b.getZsize() * 1.5);
    }

    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity caster, MagicData md) {
        if (!(level instanceof ServerLevel server)) return true;
        Target t = aim(server, caster);
        String fail = null;
        if (t == null) fail = "message.aethergolems.levitate_nothing";
        Hold h = new Hold();
        if (fail == null) {
            if (t.body != null) {
                if (stoneMass < 0) stoneMass = measureStone(server);
                h.body = t.body.getUniqueId();
                h.weight = blocksOf(t.body.getMassTracker().getMass());
                h.size = halfExtents(t.body).length();
                h.golem = golemOf(server, caster, t.body);
                if (h.golem != null) {
                    // parte de golem: um pequeno (que cabe na força da magia) sobe inteiro; um grande fica com a parte
                    // presa no lugar, se debatendo até soltar
                    double whole = blocksOf(h.golem.getBody().totalMass(server));
                    h.lift = whole <= maxBlocks(spellLevel);
                    h.weight = h.lift ? whole : Math.min(h.weight, maxBlocks(spellLevel));
                    Vector3d p0 = t.body.logicalPose().position();
                    h.pin = new Vec3(p0.x, p0.y, p0.z);
                    h.escape = 60 + 40 * spellLevel;
                }
            } else {
                h.entity = t.entity.getId();
                h.weight = entityWeight(t.entity);
                AABB b = t.entity.getBoundingBox();
                h.size = new Vec3(b.getXsize(), b.getYsize(), b.getZsize()).length() / 2;
            }
            if (h.weight > maxBlocks(spellLevel)) fail = "message.aethergolems.levitate_heavy";
        }
        if (fail != null) {
            if (caster instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable(fail, (int) Math.round(h.weight), (int) Math.round(maxBlocks(spellLevel))), true);
            }
            return false;
        }
        // segura no mínimo um pouco à frente do corpo, para a coisa não bater na cara de quem conjura
        h.dist = Math.max(t.dist, h.size + 1.6);
        if (t.body != null) h.orient.set(t.body.logicalPose().orientation());
        h.lastYaw = caster.getYRot();
        h.lastPitch = caster.getXRot();
        h.anchor = caster.getEyePosition().add(caster.getLookAngle().scale(h.dist));
        HOLDS.put(caster.getUUID(), h);
        Vec3 at = center(server, h);
        if (at != null) {
            server.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7f, 1.6f);
            server.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0f, 0.7f);
        }
        AetherGolems.LOGGER.info("[levitação] pegou {} peso {} blocos (máx {}) a {} blocos",
                t.body != null ? "corpo " + t.body.getUniqueId() : t.entity.getName().getString(),
                String.format("%.1f", h.weight), String.format("%.0f", maxBlocks(spellLevel)), String.format("%.1f", h.dist));
        return true;
    }

    /** Massa de um bloco de pedra: cria um corpo de um bloco num canto do plot, lê e apaga. */
    private static double measureStone(ServerLevel level) {
        try {
            var pos = new net.minecraft.core.BlockPos(0, level.getMaxBuildHeight() - 2, 0);
            UUID id = SablePhysics.spawnBlockBody(level, pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            ServerSubLevel s = SablePhysics.get(level, id);
            double m = s == null ? 1 : s.getMassTracker().getMass();
            if (s != null) SablePhysics.remove(s);
            AetherGolems.LOGGER.info("[levitação] massa de um bloco de pedra no Sable: {}", m);
            return m > 0 ? m : 1;
        } catch (RuntimeException e) {
            return 1;
        }
    }

    // ---------------------------------------------------------------- segurar

    /** Cada pulso (meio segundo segurando, mana base já cobrada): cobra o extra pelo peso. */
    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster, CastSource source, MagicData md) {
        Hold h = HOLDS.get(caster.getUUID());
        if (level instanceof ServerLevel && h != null && md != null && caster instanceof ServerPlayer sp && !sp.isCreative()) {
            float extra = (float) Math.min(40, 0.35 * Math.sqrt(h.weight) * 3);
            if (md.getMana() < extra) Utils.serverSideCancelCast(sp);
            else md.addMana(-extra);
        }
        super.onCast(level, spellLevel, caster, source, md);
    }

    @Override
    public void onServerCastTick(Level level, int spellLevel, LivingEntity caster, @Nullable MagicData md) {
        super.onServerCastTick(level, spellLevel, caster, md);
        if (!(level instanceof ServerLevel server)) return;
        Hold h = HOLDS.get(caster.getUUID());
        if (h == null) return;
        if (!tick(server, spellLevel, caster, h)) {
            release(server, caster, h, false);
            HOLDS.remove(caster.getUUID());
            if (caster instanceof ServerPlayer sp) Utils.serverSideCancelCast(sp);
        }
    }

    /** Leva a coisa até a mira. Devolve false se ela sumiu ou escapou. */
    private static boolean tick(ServerLevel level, int spellLevel, LivingEntity caster, Hold h) {
        h.ticks++;
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getLookAngle();
        float dYaw = Mth.wrapDegrees(caster.getYRot() - h.lastYaw);
        float dPitch = caster.getXRot() - h.lastPitch;
        h.lastYaw = caster.getYRot();
        h.lastPitch = caster.getXRot();
        h.rotating = caster.isShiftKeyDown();
        // virar o corpo carrega a coisa junto, girando como se estivesse na mão
        h.orient.premul(new Quaterniond().rotationY(Math.toRadians(-dYaw)));
        if (h.rotating) {
            // Shift: a coisa fica parada e a mira gira ela (para cima/baixo tomba, para os lados roda)
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() > 1e-4) {
                right = right.normalize();
                h.orient.premul(new Quaterniond().rotationAxis(Math.toRadians(dPitch * 1.5), right.x, right.y, right.z));
            }
            h.orient.premul(new Quaterniond().rotationY(Math.toRadians(-dYaw * 0.5)));
        } else {
            h.anchor = eye.add(look.scale(h.dist));
        }
        h.orient.normalize();
        // um balanço leve no ar: parece flutuar, não preso num trilho
        Vec3 target = h.anchor.add(0, Math.sin(h.ticks * 0.12) * 0.08, 0);
        double heavy = Mth.clamp(h.weight / maxBlocks(spellLevel), 0.0, 1.0); // 0 leve .. 1 no limite

        if (h.body != null) {
            ServerSubLevel sub = SablePhysics.get(level, h.body);
            if (sub == null || sub.isRemoved()) return false;
            Vector3d p = new Vector3d(sub.logicalPose().position());
            Vec3 pos = new Vec3(p.x, p.y, p.z);
            if (h.golem != null) {
                if (!h.golem.isAlive() || h.golem.getBody() == null || !h.golem.getBody().ownsSubLevel(h.body)) return false;
                h.golem.getBody().hold(h.body, h.lift);
                if (h.lift) {
                    // golem pequeno: a raiz dele acompanha a parte presa, e os músculos levam o resto do corpo junto
                    if (h.lastPart != null) h.golem.getBody().root().add(p.x - h.lastPart.x, p.y - h.lastPart.y, p.z - h.lastPart.z);
                    h.lastPart = new Vector3d(p);
                } else {
                    // golem grande: a parte fica presa onde foi pega (a mira só mexe um pouco), e ele força para soltar
                    Vec3 pull = target.subtract(h.pin);
                    if (pull.length() > 1.5) pull = pull.normalize().scale(1.5);
                    target = h.pin.add(pull);
                    if (--h.escape <= 0) {
                        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1.6f, 0.5f);
                        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT, pos.x, pos.y, pos.z, 40, 1, 1, 1, 0.6);
                        if (caster instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.aethergolems.levitate_broke"), true);
                        return false;
                    }
                }
            }
            if (pos.distanceTo(eye) > RANGE + 12) return false;
            Vec3 err = target.subtract(pos);
            double vmax = 18 - 10 * heavy;
            Vec3 v = err.scale(6.0 - 3.0 * heavy);
            if (v.length() > vmax) v = v.normalize().scale(vmax);
            double accel = 2.4 - 1.9 * heavy; // blocos/s por tick
            Quaterniond cur = new Quaterniond(sub.logicalPose().orientation());
            Quaterniond dq = new Quaterniond(h.orient).mul(cur.conjugate());
            if (dq.w < 0) dq.set(-dq.x, -dq.y, -dq.z, -dq.w);
            Vector3d w = GolemMath.clampLength(GolemMath.toRotationVector(dq).mul(5.0), 8.0);
            SablePhysics.drive(level, sub, new Vector3d(v.x, v.y, v.z), accel, w, 1.0 - 0.6 * heavy);
            LevitateAura.send(level, caster, boxCenter(sub), cur, halfExtents(sub), h.rotating);
        } else {
            Entity e = level.getEntity(h.entity);
            if (e == null || !e.isAlive() || e.distanceTo(caster) > RANGE + 12) return false;
            Vec3 c = e.getBoundingBox().getCenter();
            Vec3 v = target.subtract(c).scale(0.3);
            double vmax = 1.1 - 0.6 * heavy;
            if (v.length() > vmax) v = v.normalize().scale(vmax);
            e.setDeltaMovement(e.getDeltaMovement().scale(0.35).add(v.scale(0.65)));
            e.hurtMarked = true;
            e.resetFallDistance();
            e.setOnGround(false);
            if (e instanceof Mob mob) mob.getNavigation().stop();
            // criatura sem IA não aplica o próprio movimento: a magia move ela na mão
            if (e instanceof Mob mob && mob.isNoAi()) e.move(net.minecraft.world.entity.MoverType.SELF, e.getDeltaMovement());
            if (h.rotating) {
                e.setYRot(e.getYRot() + dYaw * 1.5f);
                if (e instanceof LivingEntity le) { le.yBodyRot = e.getYRot(); le.yHeadRot = e.getYRot(); }
            }
            AABB b = e.getBoundingBox();
            LevitateAura.send(level, caster, c, new Quaterniond(), new Vector3d(b.getXsize() / 2, b.getYsize() / 2, b.getZsize() / 2), h.rotating);
        }
        return true;
    }

    // ---------------------------------------------------------------- soltar

    @Override
    public void onServerCastComplete(Level level, int spellLevel, LivingEntity caster, MagicData md, boolean cancelled) {
        Hold h = HOLDS.remove(caster.getUUID());
        if (level instanceof ServerLevel server && h != null) release(server, caster, h, true);
        super.onServerCastComplete(level, spellLevel, caster, md, cancelled);
    }

    /**
     * Solta: a coisa sai com o embalo que tinha (um tranco com a mira antes de soltar vira arremesso; parado, ela só
     * cai). Um empurrão a mais na direção do movimento dá peso ao "jogar".
     */
    private void release(ServerLevel level, LivingEntity caster, Hold h, boolean throwIt) {
        LevitateAura.stop(level, caster);
        Vec3 at = center(level, h);
        float power = getSpellPower(1, caster);
        if (h.body != null) {
            ServerSubLevel sub = SablePhysics.get(level, h.body);
            if (sub == null) return;
            Vector3d v = SablePhysics.linearVelocity(sub);
            if (throwIt && v.length() > 3) SablePhysics.push(level, sub, new Vector3d(v).mul(0.6), new Vector3d());
            THROWN.add(new Thrown(h.body, -1, caster.getUUID(), h.weight, power));
        } else {
            Entity e = level.getEntity(h.entity);
            if (e == null) return;
            Vec3 v = e.getDeltaMovement();
            if (throwIt && v.length() > 0.25) { e.setDeltaMovement(v.scale(1.6)); e.hurtMarked = true; }
            THROWN.add(new Thrown(null, e.getId(), caster.getUUID(), h.weight, power));
        }
        if (at != null) level.playSound(null, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    /**
     * Arremessos em voo (chamado a cada tick do servidor): um corpo de blocos rápido fere e empurra quem atravessar;
     * uma criatura arremessada se machuca ao bater numa parede.
     */
    public static void tickThrown(ServerLevel level) {
        for (Iterator<Thrown> it = THROWN.iterator(); it.hasNext(); ) {
            Thrown t = it.next();
            if (++t.ticks > 60) { it.remove(); continue; }
            Entity owner = level.getEntity(t.caster);
            if (t.body != null) {
                ServerSubLevel sub = SablePhysics.get(level, t.body);
                if (sub == null || sub.isRemoved()) { it.remove(); continue; }
                Vector3d v = SablePhysics.linearVelocity(sub);
                double speed = v.length();
                if (speed < 6) continue;
                var bb = sub.boundingBox();
                AABB box = new AABB(bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ()).inflate(0.3);
                for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, box)) {
                    if (victim == owner || !t.hit.add(victim.getId())) continue;
                    float dmg = (float) Math.min(t.power * 4, speed * 0.35 * Math.cbrt(t.weight) * (1 + t.power * 0.1));
                    victim.hurt(owner instanceof LivingEntity le ? level.damageSources().indirectMagic(owner, le) : level.damageSources().magic(), dmg);
                    Vec3 kb = new Vec3(v.x, v.y, v.z).normalize().scale(Math.min(2.5, speed * 0.08));
                    victim.push(kb.x, kb.y * 0.5 + 0.2, kb.z);
                    victim.hurtMarked = true;
                }
            } else {
                Entity e = level.getEntity(t.entity);
                if (e == null || !e.isAlive()) { it.remove(); continue; }
                double speed = e.getDeltaMovement().length();
                if (e.horizontalCollision && speed > 0.5 && t.hit.add(0)) {
                    e.hurt(level.damageSources().flyIntoWall(), (float) Math.min(t.power * 3, speed * 6));
                }
            }
        }
    }

    // ---------------------------------------------------------------- utilidades

    /** Meia-medida da caixa dos blocos do corpo (no espaço do próprio corpo). */
    public static Vector3d halfExtents(ServerSubLevel sub) {
        BoundingBox3ic b = sub.getPlot().getBoundingBox();
        if (b == null) return new Vector3d(0.5);
        return new Vector3d((b.maxX() - b.minX() + 1) / 2.0, (b.maxY() - b.minY() + 1) / 2.0, (b.maxZ() - b.minZ() + 1) / 2.0);
    }

    /** Centro da caixa dos blocos do corpo, no mundo (o centro de massa pode ficar torto, a aura envolve a caixa). */
    public static Vec3 boxCenter(ServerSubLevel sub) {
        BoundingBox3ic b = sub.getPlot().getBoundingBox();
        var p = sub.logicalPose().position();
        if (b == null) return new Vec3(p.x(), p.y(), p.z());
        Vector3d c = new Vector3d((b.minX() + b.maxX() + 1) / 2.0, (b.minY() + b.maxY() + 1) / 2.0, (b.minZ() + b.maxZ() + 1) / 2.0);
        sub.logicalPose().transformPosition(c);
        return new Vec3(c.x, c.y, c.z);
    }

    private static @Nullable Vec3 center(ServerLevel level, Hold h) {
        if (h.body != null) {
            ServerSubLevel s = SablePhysics.get(level, h.body);
            if (s == null) return null;
            var p = s.logicalPose().position();
            return new Vec3(p.x(), p.y(), p.z());
        }
        Entity e = level.getEntity(h.entity);
        return e == null ? null : e.getBoundingBox().getCenter();
    }
}
