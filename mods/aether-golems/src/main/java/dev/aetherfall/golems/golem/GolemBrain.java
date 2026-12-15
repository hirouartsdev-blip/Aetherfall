package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.physics.GolemMath;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.UUID;

/**
 * O que o golem decide fazer: ficar parado, andar numa direção, perseguir e golpear uma criatura,
 * ou ir até um ponto e golpear o chão. O golpe depende do tamanho do alvo: martelo ajoelhado nos pequenos,
 * soco reto nos do tamanho dele, gancho de baixo para cima nos grandes, e giratório quando está cercado. Escreve a pose do esqueleto e move a "raiz" do corpo;
 * os músculos (GolemBody) fazem os blocos seguirem com física.
 */
public class GolemBrain {

    public enum Mode { IDLE, WALK, ATTACK, SLAM, HAND, KNEEL }
    private enum Action { NONE, JAB, HAMMER, UPPERCUT, SPIN, STOMP, SMASH, THROW_ROCK, THROW_ARM, GRAB_CLUB, CLUB, SLAM,
        /** sem pernas: varrida com um braço e martelada de cima, deitado */
        SWIPE, POUND,
        /** alguém em cima dele: se sacode e dá um tapa no próprio ombro; alguém dentro: explode e se remonta */
        SHAKE, BURST,
        /** preso no caminho: soca o que está na frente */
        BREACH,
        /** comando "Mão": ajoelha, põe a mão no chão na frente do mago e levanta com ele até o ombro */
        OFFER_HAND }

    /** Ticks seguidos no mesmo golpe (um golpe que não termina é cortado: nada de ficar em loop). */
    private int actionGuard;
    /** Depois de falhar em arrancar pedra (terreno ruim), não tenta arremessar de novo por um tempo: vai a pé. */
    private int noThrowTicks;
    private int reactCooldown, burstCooldown, shakesInRow;
    private final java.util.List<UUID> intruders = new java.util.ArrayList<>();
    private boolean wasCrippled, breachTried;
    private Mode lastMode = Mode.IDLE;
    /** Comando Mão: 0 estendendo, 1 esperando subir, 2 levantando, 3 segurando no alto. */
    private int handPhase, handOn;
    private double crawl;

    private Mode mode = Mode.IDLE;
    private @Nullable UUID target;
    private final Vector3d point = new Vector3d();
    private final Vector3d walkDir = new Vector3d();

    private Action action = Action.NONE;
    private int actionTick;
    private boolean leftArm;
    private int cooldown;
    private double gait;
    private int stuckTicks;
    /** Quem já levou o golpe atual (cada um apanha uma vez por ataque). */
    private final java.util.Set<UUID> hit = new java.util.HashSet<>();
    private final java.util.Set<BlockPos> blocksHit = new java.util.HashSet<>();
    /** Golpes dados (a cada quatro, um giratório). */
    private int attacks;
    /** O que ele segura e arremessa (pedregulhos, pedaços do corpo). */
    private final GolemProjectiles projectiles = new GolemProjectiles();
    private int throwsDone;
    /** Arremessos seguidos sem chegar perto: depois de alguns, ele para de arremessar e vai para cima. */
    private int throwStreak;
    private int clubCooldown;
    private boolean clubLanded;
    private double clubAngle;

    /** Próximo golpe escolhido enquanto se aproxima. */
    private Action planned = Action.JAB;
    /** Só para o teste automático: força o próximo golpe. */
    private @Nullable Action forced;

    public void debugForce(@Nullable String name) { forced = name == null ? null : Action.valueOf(name); }

    public boolean holdingClub() { return projectiles.holdingClub(); }

    /** Distância lateral do ombro ao centro e alcance horizontal confortável do golpe. */
    private static final double SHOULDER_X = 5.5, REACH = 7.5;


    public Mode mode() { return mode; }

    /** Golpe em andamento (para depurar/testar). */
    public String actionName() { return action.name(); }

    /** Ajoelhado depois do golpe no chão, com os braços apoiados (a hora de subir correndo por eles). */
    public boolean slamHolding() { return action == Action.SLAM && actionTick > 46 && actionTick <= 105; }

    // ------------------------------------------------------------------ comandos

    public void attack(LivingEntity entity) {
        mode = Mode.ATTACK;
        target = entity.getUUID();
    }

    public void slam(Vec3 at) {
        mode = Mode.SLAM;
        point.set(at.x, at.y, at.z);
        target = null;
        aimed = false;
    }

    /** Soco mirado num bloco (pilar, parede, topo de algo): vai até alcançar e soca exatamente aquele ponto. */
    public void strikeAt(Vec3 at) {
        slam(at);
        aimed = true;
    }

    /** O golpe da ordem é um soco num ponto (true) ou a martelada no chão (false). */
    private boolean aimed;
    private int aimedPunches;

    public void walk(Vec3 direction) {
        Vec3 d = new Vec3(direction.x, 0, direction.z);
        if (d.lengthSqr() < 1e-6) return;
        d = d.normalize();
        mode = Mode.WALK;
        walkDir.set(d.x, 0, d.z);
        target = null;
        stuckTicks = 0;
    }

    /** Um membro foi cortado (Zoltraak na junta): ele cai como corpo físico e depois vira entulho. */
    public void severed(GolemBody.Detached part) {
        projectiles.dropSevered(part);
    }

    /** Levou um golpe pesado: perde o golpe que estava dando e fica um instante sem atacar. */
    public void stagger(int ticks) {
        if (action != Action.NONE && action != Action.BURST && action != Action.SHAKE) finishAction(Math.max(cooldown, ticks));
        else cooldown = Math.max(cooldown, ticks);
    }

    public void stop() {
        mode = Mode.IDLE;
        target = null;
    }

    /** Mão: vai até o mago, ajoelha e estende a mão no chão; quando ele sobe, levanta devagar até o ombro. */
    public void offerHand(LivingEntity who) {
        mode = Mode.HAND;
        target = who.getUUID();
        handPhase = 0;
        handOn = 0;
    }

    /** Abaixar: agacha com as mãos no chão e fica assim (rampa para subir) até o próximo comando. */
    public void kneel() {
        mode = Mode.KNEEL;
        target = null;
    }

    /** Alvo atual (para o teste/depuração). */
    public @Nullable UUID targetId() { return target; }

    // ------------------------------------------------------------------ tick

    /** Tamanho do golem que este cérebro controla (1 = o grande). */
    private double size = 1.0;

    public void tick(ServerLevel level, GolemCoreEntity core, GolemBody body) {
        size = body.scale();
        GolemPose want = restPose();
        double follow = 0.2;
        body.setAgility(1.0);
        projectiles.setArmOrientation(projectiles.holding() ? body.forearmOrientation(level, leftArm) : null);
        projectiles.tick(level, core, body, holdPoint(level, body), projectiles.holding() ? body.forearmWorld(level, leftArm) : null);
        body.setHeld(projectiles.heldSubLevel());

        if (body.state() == GolemBody.State.ASSEMBLING && !body.kind().grows()) {
            // nasce do chão: agachado com as mãos no chão, e vai se erguendo conforme os blocos chegam
            action = Action.NONE;
            projectiles.drop();
            double prog = body.assemblyProgress();
            double crouch = 1.0 - smooth((prog - 0.35) / 0.65) * 0.6; // completo ainda fica meio agachado; levanta depois
            GolemPose risen = restPose();
            risen.approach(emergePose(), crouch);
            body.pose().approach(risen, 0.08);
            rising = 1;
            return;
        }
        if (body.state() != GolemBody.State.ACTIVE) {
            // o golem da natureza ainda brotando: só segura a pose de descanso
            action = Action.NONE;
            projectiles.drop();
            body.pose().approach(want, follow);
            return;
        }
        boolean crippled = !body.isStanding();
        if (crippled != wasCrippled) {
            wasCrippled = crippled;
            action = Action.NONE;
            projectiles.drop();
            if (crippled) {
                // perdeu as pernas: não para — desce o tronco e continua com os braços
                rising = 0;
                dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] sem pernas ({} de pé): rastejando e lutando com os braços", body.legsHolding());
            } else {
                // as pernas voltaram a crescer: levanta devagar
                body.pose().set(emergePose());
                rising = 1;
                dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] pernas de volta: levantando");
            }
        }
        if (lastMode == Mode.KNEEL && mode != Mode.KNEEL && !crippled) rising = 1; // estava abaixado: levanta devagar
        lastMode = mode;
        if (body.consumeStandUp()) {
            // caiu: larga o que estava fazendo e levanta devagar, agachado primeiro
            action = Action.NONE;
            projectiles.drop();
            body.pose().set(emergePose());
            rising = 1;
        }
        body.setBusy(action != Action.NONE || mode == Mode.SLAM || mode == Mode.KNEEL || (rising > 0 && rising < 110));
        if (rising > 0 && rising < 110) {
            // terminou de montar: levanta devagar, pesado, até ficar de pé
            rising++;
            GolemPose up = restPose();
            up.approach(emergePose(), 0.4 * (1 - rising / 110.0));
            body.setAgility(0.7);
            body.pose().approach(up, 0.05);
            if (rising == 30 || rising == 75) {
                Vector3d r = body.root();
                level.playSound(null, r.x, r.y, r.z, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 2.0f, 0.4f);
                dev.aetherfall.golems.net.CameraShake.send(level, r.x, r.y - 8, r.z, 0.5f, 30f);
            }
            return;
        }
        rising = 0;
        if (cooldown > 0) cooldown--;
        if (clubCooldown > 0) clubCooldown--;
        if (noThrowTicks > 0) noThrowTicks--;
        if (reactCooldown > 0) reactCooldown--;
        if (burstCooldown > 0) burstCooldown--;
        // rede de segurança: nenhum golpe dura para sempre (a mão estendida cuida do próprio tempo)
        if (action != Action.NONE && action != Action.OFFER_HAND && ++actionGuard > 400) {
            dev.aetherfall.golems.AetherGolems.LOGGER.warn("[golem] golpe {} não terminou em 20 s: cortando", action);
            projectiles.drop();
            finishAction(20);
        }

        // alguém subiu nele ou entrou nele: tira de lá antes de qualquer outra coisa
        if (action == Action.NONE && reactCooldown == 0 && level.getGameTime() % 5 == 0) react(level, core, body);

        double speed = 0; // blocos por tick que a raiz anda neste tick
        Vector3d root = body.root();

        switch (mode) {
            case IDLE -> lookAtNearestPlayer(level, body, want);
            case WALK -> {
                turnTowards(body, root.x + walkDir.x, root.z + walkDir.z);
                speed = walkSpeed(body, root.x + walkDir.x * 10, root.z + walkDir.z * 10);
                // parede alta demais na frente (saindo de um buraco, barranco): em vez de empurrar a parede com as
                // pernas (enrosca e perde a canela), soca a borda até abrir uma rampa, algumas vezes, antes de desistir
                if (stuckTicks == 0) walkBreaches = 0;
                if (action == Action.NONE && !crippled && walkBreaches < 4 && stuckTicks > 30 + walkBreaches * 50) {
                    walkBreaches++;
                    startAction(Action.BREACH);
                }
            }
            case ATTACK -> speed = attackTick(level, core, body, crippled);
            case SLAM -> {
                double d = horizontal(root, point.x, point.z);
                turnTowards(body, point.x, point.z);
                if (aimed) {
                    // soco mirado: chega até o braço alcançar e soca o ponto exato
                    double reach = 6.5 * body.scale();
                    if (action == Action.NONE && d > reach) speed = walkSpeed(body, point.x, point.z);
                    else if (action == Action.NONE && facing(body, point.x, point.z) < 25 && cooldown == 0) startAction(Action.BREACH);
                } else if (action == Action.NONE && d > 9.0) speed = walkSpeed(body, point.x, point.z);
                else if (action == Action.NONE && facing(body, point.x, point.z) < 20 && cooldown == 0) {
                    startAction(crippled ? Action.POUND : Action.SLAM);
                }
            }
            case HAND -> speed = handTick(level, body);
            case KNEEL -> {
                // abaixado, com as mãos no chão: rampa para subir; fica assim até outro comando
                want.set(emergePose());
                want.offset.y = crippled ? 0 : -2.8;
                follow = 0.05;
                body.setAgility(0.7);
            }
        }

        if (action != Action.NONE) speed = 0;
        if (body.isHeld()) {
            // uma parte presa pela levitação: não anda; se sacode para soltar (a cada pouco, não sem parar)
            speed = 0;
            if (action == Action.NONE && cooldown == 0 && level.getGameTime() % 30 == 0) startAction(Action.SHAKE);
        }
        if (crippled) speed *= 0.35; // se arrastando com os braços
        // debaixo d'água: anda pelo fundo, mais pesado, soltando bolhas do corpo
        Vector3d cw = body.coreWorld(level);
        if (level.getFluidState(net.minecraft.core.BlockPos.containing(cw.x, cw.y, cw.z)).is(net.minecraft.tags.FluidTags.WATER)) {
            speed *= 0.6;
            if (level.getGameTime() % 4 == 0) {
                double sz = 3 * size;
                level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, cw.x, cw.y, cw.z, (int) (6 + 10 * size), sz, 2 * sz, sz, 0.1);
            }
            if (level.getGameTime() % 30 == 0) {
                level.playSound(null, cw.x, cw.y, cw.z, SoundEvents.CONDUIT_AMBIENT_SHORT, SoundSource.HOSTILE, 1.0f, 0.5f);
            }
        }
        double moved = moveRoot(level, body, speed);
        if (crippled) {
            crawlPose(level, body, want, moved);
        } else {
            // só anima os passos se a raiz andou DE VERDADE (antes ele "andava no lugar" balançando os braços preso)
            animateGait(want, moved);
            footsteps(level, body, moved);
        }

        switch (action) {
            case JAB -> follow = jab(level, core, body, want);
            case HAMMER -> follow = hammer(level, core, body, want);
            case UPPERCUT -> follow = uppercut(level, core, body, want);
            case SPIN -> follow = spin(level, core, body, want);
            case STOMP -> follow = stomp(level, core, body, want);
            case SMASH -> follow = smash(level, core, body, want);
            case THROW_ROCK -> follow = throwRock(level, core, body, want);
            case THROW_ARM -> follow = throwArm(level, core, body, want);
            case GRAB_CLUB -> follow = grabClub(level, core, body, want);
            case CLUB -> follow = clubSwing(level, core, body, want);
            case SLAM -> follow = slamGround(level, core, body, want);
            case SWIPE -> follow = swipe(level, core, body, want);
            case POUND -> follow = pound(level, core, body, want);
            case SHAKE -> follow = shake(level, core, body, want, crippled);
            case BURST -> follow = burst(level, core, body, want);
            case BREACH -> follow = breach(level, core, body, want);
            case OFFER_HAND -> follow = offerHandAction(level, body, want);
            default -> {}
        }
        // o punho encostou no corpo de outro golem: o braço para ali (empurra, não atravessa)
        if (!Double.isNaN(armBlock) && action != Action.NONE) {
            if (leftArm) want.shoulderL = armBlock; else want.shoulderR = armBlock;
            if (leftArm) want.elbowL = Math.min(want.elbowL, 0.3); else want.elbowR = Math.min(want.elbowR, 0.3);
        }
        body.pose().approach(want, follow);
    }

    private void startAction(Action a) {
        if (a == Action.NONE) return;
        action = a;
        actionTick = 0;
        actionGuard = 0;
        attacks++;
        armBlock = Double.NaN;
        hit.clear(); blocksHit.clear();
    }

    // ------------------------------------------------------------------ ataque

    private double attackTick(ServerLevel level, GolemCoreEntity core, GolemBody body, boolean crippled) {
        Vector3d root = body.root();
        LivingEntity t = target(level);
        if (t == null || !t.isAlive() || t.distanceToSqr(root.x, root.y, root.z) > 80 * 80
                || (t instanceof GolemCoreEntity g && (g.getBody() == null || g.getBody().state() == GolemBody.State.COLLAPSING))) {
            stop();
            return 0;
        }
        Vec3 tc = GolemCombat.centerOf(level, t);
        double d = horizontal(root, tc.x, tc.z);
        if (action == Action.NONE) {
            planned = crippled ? chooseCrippled(level, core, body, t, d) : chooseMove(level, core, body, t);
            // o braço (ou pé) do lado em que o alvo está; sem esse antebraço, o outro; com a clava, o que segura
            if (!projectiles.holdingClub()) leftArm = pickArm(body, tc.x, tc.z);
        }
        // vira só o bastante para alinhar o ombro do braço que vai bater (o giratório não precisa)
        double offset = planned == Action.SPIN ? 0 : Math.toDegrees(Math.atan2(SHOULDER_X * body.scale(), Math.max(d, 1)));
        float extra = (float) (leftArm ? offset : -offset);
        if (action != Action.SPIN && action != Action.SHAKE && action != Action.BURST) turnTowards(body, tc.x, tc.z, extra);
        double reach = reach(planned) * body.scale() + targetRadius(t);
        double speed = 0;
        if (action == Action.NONE && d > reach - 0.5) speed = walkSpeed(body, tc.x, tc.z);
        // em cima demais (o braço não tem espaço para acertar, e golem contra golem se enroscam): dá um passo para trás
        boolean melee = planned != Action.THROW_ROCK && planned != Action.THROW_ARM && planned != Action.GRAB_CLUB && planned != Action.STOMP;
        double minD = t instanceof GolemCoreEntity ? reach * 0.72 : reach * 0.55; // golem contra golem: sem se enroscar
        if (action == Action.NONE && melee && d < Math.max(3.0, minD)) speed = -0.6 * GolemConfig.WALK_SPEED.get() / 20.0 * (0.55 + 0.45 * body.scale());
        if (action == Action.NONE && planned != Action.NONE && d <= reach + 1 && cooldown == 0 && facing(body, tc.x, tc.z, extra) < 20) {
            startAction(planned);
        }
        // preso no caminho (degrau alto, parede): primeiro soca o que está na frente; se não adiantar,
        // se desfaz e se remonta mais à frente, na direção do alvo
        if (stuckTicks == 0) breachTried = false;
        if (action == Action.NONE && stuckTicks > 40 && !breachTried && !crippled) {
            breachTried = true;
            startAction(Action.BREACH);
        }
        if (stuckTicks > 260 && action == Action.NONE) reformToward(level, body, tc.x, tc.z);
        return speed;
    }

    /** Raio do alvo para o alcance: um golem é largo (o punho encosta no corpo, não no núcleo). */
    private static double targetRadius(LivingEntity t) {
        // um golem é largo: o punho encosta no peito/ombro dele, bem antes do núcleo
        return t instanceof GolemCoreEntity g && g.getBody() != null ? 5.5 * g.getBody().scale() : t.getBbWidth() / 2;
    }

    /** Braço do lado do ponto; se esse antebraço não existe mais, usa o outro. */
    private static boolean pickArm(GolemBody body, double x, double z) {
        boolean left = localX(body, x, z) >= 0;
        if (!body.hasForearm(left) && body.hasForearm(!left)) return !left;
        return left;
    }

    /** Sem pernas: deitado, só os braços. Varre com um braço ou martela de cima; longe, arremessa pedra. */
    private Action chooseCrippled(ServerLevel level, GolemCoreEntity core, GolemBody body, LivingEntity t, double d) {
        if (forced != null && (forced == Action.SWIPE || forced == Action.POUND)) return forced;
        if (!body.hasForearm(true) && !body.hasForearm(false)) return Action.NONE; // sem mãos: espera crescer
        if (d > 16 * Math.max(0.6, body.scale()) && noThrowTicks == 0) return Action.THROW_ROCK;
        Vector3d r = body.root();
        long around = enemiesAround(level, core, new Vec3(r.x, r.y + body.shape().feetY(), r.z), 10).size();
        if (around >= 3) return Action.SWIPE;
        return attacks % 2 == 0 ? Action.POUND : Action.SWIPE;
    }

    /** Desfaz o corpo e se remonta uns blocos à frente, na direção do ponto (destravar). */
    private void reformToward(ServerLevel level, GolemBody body, double tx, double tz) {
        if (body.kind().grows() || reformCooldown > 0) { if (mode == Mode.WALK) stop(); return; }
        Vector3d root = body.root();
        Vec3 dir = new Vec3(tx - root.x, 0, tz - root.z);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize().scale(6);
        double nx = root.x + dir.x, nz = root.z + dir.z;
        double ny = groundUnderFeet(level, nx, nz, body.yaw(), root.y + body.shape().feetY() + 6 * body.scale()) - body.shape().feetY();
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] preso no caminho do alvo: remontando {} blocos à frente", 6);
        body.reformAt(level, new Vector3d(nx, ny, nz));
        stuckTicks = 0;
        lagTicks = 0;
        reformCooldown = 200;
    }

    // ------------------------------------------------------------------ intrusos

    /** Quem ele tira de cima: jogador que não é o dono (nem aliado), monstro, ou o próprio alvo. */
    private boolean isIntruder(GolemCoreEntity core, @Nullable Entity owner, LivingEntity e) {
        if (e == core || e == owner || e instanceof GolemCoreEntity || !e.isAlive()) return false;
        if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) return false;
        if (owner != null && (SummonManager.getOwner(e) == owner || e.isAlliedTo(owner))) return false;
        return e.getUUID().equals(target) || e instanceof Player || e instanceof net.minecraft.world.entity.monster.Enemy;
    }

    private void react(ServerLevel level, GolemCoreEntity core, GolemBody body) {
        if (!GolemConfig.SHAKE_OFF_RIDERS.get()) return;
        Vector3d r = body.root();
        Entity owner = SummonManager.getOwner(core);
        intruders.clear();
        boolean inside = false;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(r.x - 9 * size, r.y - 12 * size, r.z - 9 * size, r.x + 9 * size, r.y + 10 * size, r.z + 9 * size))) {
            if (!isIntruder(core, owner, e)) continue;
            // caído no chão (sem pernas) ele luta corpo a corpo: bicho encostado no corpo deitado não é intruso
            if (body.isCrippled() && !(e instanceof Player)) continue;
            GolemBody.Contact c = body.contactOf(level, e);
            if (c == GolemBody.Contact.NONE) continue;
            intruders.add(e.getUUID());
            if (c == GolemBody.Contact.IN) inside = true;
        }
        if (intruders.isEmpty()) { shakesInRow = 0; return; }
        projectiles.drop();
        boolean canBurst = burstCooldown == 0 && !body.kind().grows();
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] {} intruso(s) {} (sacudidas seguidas {})", intruders.size(),
                inside ? "DENTRO" : "em cima", shakesInRow);
        startAction((inside || shakesInRow >= 2) && canBurst ? Action.BURST : Action.SHAKE);
    }

    private java.util.List<LivingEntity> intruderEntities(ServerLevel level) {
        java.util.List<LivingEntity> out = new java.util.ArrayList<>();
        for (UUID id : intruders) if (level.getEntity(id) instanceof LivingEntity le && le.isAlive()) out.add(le);
        return out;
    }

    /** Empurra quem está em cima para fora do corpo (do centro do tronco para fora, e para cima). */
    private void shove(ServerLevel level, GolemCoreEntity core, GolemBody body, LivingEntity e, double out, double up, float dmg) {
        Vector3d c = body.coreWorld(level);
        Vec3 away = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
        if (away.lengthSqr() < 0.25) away = new Vec3(level.random.nextDouble() - 0.5, 0, level.random.nextDouble() - 0.5);
        away = away.normalize().scale(out);
        e.push(away.x, up, away.z);
        e.hurtMarked = true;
        if (dmg > 0) e.hurt(level.damageSources().mobAttack(core), dmg);
    }

    /**
     * Sacudida: o tronco torce de um lado para o outro, os ombros dão trancos para cima e ele pula no lugar;
     * a cada tranco quem está em cima é jogado para fora. No fim, o braço do lado de quem insiste sobe e desce
     * num tapa em cima do próprio ombro.
     */
    private double shake(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p, boolean crippled) {
        int t = ++actionTick;
        double s = Math.sin(t * 0.9);
        java.util.List<LivingEntity> who = intruderEntities(level);
        if (t == 1) {
            Vector3d r = body.root();
            level.playSound(null, r.x, r.y, r.z, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.0f, 0.5f);
            level.playSound(null, r.x, r.y, r.z, SoundEvents.IRON_GOLEM_HURT, SoundSource.HOSTILE, 2.0f, 0.4f);
        }
        if (t <= 28) {
            p.twist = 0.6 * s;
            p.lean = 0.18 * Math.sin(t * 0.45) + (crippled ? 0.4 : 0);
            p.shoulderL = 0.9 + 1.0 * Math.max(0, s);
            p.shoulderR = 0.9 + 1.0 * Math.max(0, -s);
            p.spreadL = p.spreadR = 0.95;
            p.elbowL = p.elbowR = 1.1;
            if (!crippled) {
                p.offset.y = -0.8 + 0.9 * Math.abs(s); // pula no lugar
                p.hipL = p.hipR = 0.35;
                p.kneeL = p.kneeR = 0.6;
            }
            body.setAgility(3.2);
            if (t % 7 == 3) {
                for (LivingEntity e : who) shove(level, core, body, e, 1.3, 0.75, damage(0.12));
                Vector3d c = body.coreWorld(level);
                dev.aetherfall.golems.net.CameraShake.send(level, c.x, c.y, c.z, 0.7f, 24f);
            }
            return 0.5;
        }
        // tapa: o braço do lado do intruso sobe e desce em cima do ombro (a mão atravessa o próprio corpo)
        LivingEntity first = who.isEmpty() ? null : who.get(0);
        boolean side = first == null ? leftArm : localX(body, first.getX(), first.getZ()) >= 0;
        if (t == 29) { leftArm = side; hit.clear(); }
        if (t <= 38) {
            setArm(p, leftArm, 3.0, 0.5);
            p.twist = (leftArm ? -0.25 : 0.25);
            return 0.2;
        }
        if (t <= 46) {
            Vec3 at = first != null ? first.position() : new Vec3(body.coreWorld(level).x, body.coreWorld(level).y + 5, body.coreWorld(level).z);
            setArm(p, leftArm, Math.max(2.2, body.shoulderAngleTo(level, leftArm, at, 2.6)), 2.2);
            body.setAgility(3.0);
            for (LivingEntity e : who) {
                Vector3d f = body.fistWorld(level, leftArm);
                if (f != null && !hit.contains(e.getUUID()) && e.distanceToSqr(f.x, f.y, f.z) < 4.5 * 4.5) {
                    hit.add(e.getUUID());
                    shove(level, core, body, e, 1.8, 0.9, damage(0.6));
                    level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 1.5f, 0.6f);
                    level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + 1, e.getZ(), 20, 0.5, 0.5, 0.5, 0.3);
                }
            }
            return 0.5;
        }
        if (t >= 56) {
            shakesInRow++;
            finishAction(10);
            reactCooldown = 6;
        }
        return 0.1;
    }

    /**
     * Alguém DENTRO dele (cavou até o peito) ou que não sai de cima: o golem treme, se desfaz numa explosão de blocos
     * que joga todo mundo longe, e se remonta no mesmo lugar.
     */
    private double burst(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        Vector3d c = body.coreWorld(level);
        if (t == 1) {
            level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 2.0f, 0.6f);
            level.playSound(null, c.x, c.y, c.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.0f, 0.5f);
        }
        if (t < 24) { // encolhe tremendo, com luz vazando das juntas
            p.set(emergePose());
            p.offset.y = -1.5;
            p.twist = 0.12 * Math.sin(t * 2.1);
            p.shoulderL = p.shoulderR = 0.3;
            p.spreadL = p.spreadR = 0.1;
            p.elbowL = p.elbowR = 2.0;
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 6, 3.0, 4.0, 2.0, 0.08);
            level.sendParticles(ParticleTypes.SMALL_FLAME, c.x, c.y, c.z, 4, 3.0, 4.0, 2.0, 0.02);
            body.setAgility(2.0);
            return 0.15;
        }
        // PUM: todo mundo voa e o corpo se desfaz em blocos que voltam a se montar
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c.x, c.y, c.z, c.x, c.y, c.z).inflate(11))) {
            if (!isIntruder(core, SummonManager.getOwner(core), e)) continue;
            shove(level, core, body, e, 2.6, 1.1, damage(0.7));
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.CLOUD, c.x, c.y, c.z, 80, 4, 5, 4, 0.15);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3.0f, 0.5f);
        dev.aetherfall.golems.net.CameraShake.send(level, c.x, c.y, c.z, 1.6f, 48f);
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] explodiu para tirar intrusos e vai se remontar");
        burstCooldown = 600;
        shakesInRow = 0;
        reactCooldown = 60;
        finishAction(30);
        body.burstAndReform(level);
        return 0.2;
    }

    /** Preso na frente de um degrau/parede: soca para a frente, na altura do obstáculo, para abrir caminho. */
    private double breach(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        if (t <= 14) {
            setArm(p, leftArm, -0.6, 1.6);
            p.twist = 0.4 * side;
            return 0.14;
        }
        if (t <= 28) {
            Vec3 aim = mode == Mode.SLAM && aimed ? new Vec3(point.x, point.y, point.z) : groundAhead(body, leftArm, 6.5).add(0, 2.5, 0);
            setArm(p, leftArm, body.shoulderAngleTo(level, leftArm, aim, 1.2), 0.0);
            p.twist = -0.35 * side;
            if (mode == Mode.SLAM && aimed) {
                double[] rc = reachCenter(body, leftArm, aim);
                p.twist = Mth.clamp(rc[0], -0.9, 0.9);
                setSpread(p, leftArm, rc[1]);
            }
            p.lean = 0.35;
            p.offset.y = -1.2;
            body.setAgility(3.0);
            strike(level, core, body, leftArm, damage(0.8), 1.2, 0.3);
            if (mode == Mode.SLAM && aimed) {
                // soco mirado: quando a mão chega perto do ponto mandado, aquele bloco (e os encostados) quebra
                Vector3d f = body.fistWorld(level, leftArm);
                if (f != null && new Vec3(f.x, f.y, f.z).distanceTo(new Vec3(point.x, point.y, point.z)) < 4.5 * size)
                    breakBlocks(level, core, body, new Vec3(point.x, point.y, point.z), 1.6 * Math.max(size, 0.6), 4);
            }
            return 0.5;
        }
        if (t >= 42) {
            finishAction(4);
            leftArm = !leftArm;
            if (mode == Mode.SLAM && aimed) {
                // ordem cumprida quando o bloco mandado sumiu; senão soca de novo (no máximo algumas vezes)
                boolean gone = level.getBlockState(BlockPos.containing(point.x, point.y, point.z)).isAir();
                if (gone || ++aimedPunches >= 4) { aimedPunches = 0; stop(); }
            }
        }
        return 0.09;
    }

    // ------------------------------------------------------------------ sem pernas

    /** Deitado de barriga: cabeça erguida, braços à frente; andando, os braços puxam o corpo alternados. */
    private void crawlPose(ServerLevel level, GolemBody body, GolemPose p, double moved) {
        p.lean = 0.55;
        p.headPitch = -0.45;
        p.shoulderL = p.shoulderR = 1.0;
        p.elbowL = p.elbowR = 0.35;
        p.spreadL = p.spreadR = 0.3;
        p.hipL = p.hipR = 1.2;     // a perna que sobrou ajoelha
        p.kneeL = p.kneeR = 1.7;
        if (moved <= 0) return;
        crawl += 2 * Math.PI * moved / 3.5;
        double s = Math.sin(crawl);
        p.shoulderL = 1.0 + 0.7 * s;
        p.shoulderR = 1.0 - 0.7 * s;
        p.twist = 0.12 * s;
        if (level.getGameTime() % 9 == 0) {
            Vector3d f = body.fistWorld(level, s > 0 ? false : true);
            if (f != null) {
                int gy = Ground.top(level, f.x, f.z, f.y);
                BlockState g = level.getBlockState(BlockPos.containing(f.x, gy - 1, f.z));
                level.playSound(null, f.x, gy, f.z, SoundEvents.GRAVEL_BREAK, SoundSource.HOSTILE, 2.0f, 0.5f);
                if (!g.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, g), f.x, gy + 0.2, f.z, 20, 1.0, 0.2, 1.0, 0.1);
                dev.aetherfall.golems.net.CameraShake.send(level, f.x, gy, f.z, 0.3f, 20f);
            }
        }
    }

    private static void setSpread(GolemPose p, boolean left, double v) {
        if (left) p.spreadL = v; else p.spreadR = v;
    }

    /** Sem pernas: abre o braço para o lado e varre o chão na frente dele. */
    private double swipe(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        LivingEntity tg = target(level);
        Vec3 aim = tg != null ? GolemCombat.centerOf(level, tg) : groundAhead(body, leftArm, 8);
        p.lean = 0.5;
        p.headPitch = -0.45;
        if (t <= 16) { // abre o braço bem para o lado e torce o tronco
            setArm(p, leftArm, 1.2, 0.3);
            setSpread(p, leftArm, 1.35);
            p.twist = 0.75 * side;
            return 0.14;
        }
        if (t <= 30) { // varre
            setSpread(p, leftArm, 0.25);
            setArm(p, leftArm, body.shoulderAngleTo(level, leftArm, aim, 1.4), 0.1);
            p.twist = -0.6 * side;
            body.setAgility(3.0);
            strike(level, core, body, leftArm, damage(1.1), 1.8, 0.5);
            return 0.45;
        }
        if (t <= 36) return 0.0;
        if (t >= 52) finishAction(10);
        return 0.08;
    }

    /** Sem pernas: ergue o braço por cima e desce o punho no alvo (ou no ponto do comando). */
    private double pound(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        LivingEntity tg = target(level);
        Vec3 aim = tg != null ? (tg instanceof GolemCoreEntity ? GolemCombat.centerOf(level, tg) : tg.position().add(0, 0.5, 0))
                : new Vec3(point.x, point.y, point.z);
        p.headPitch = -0.5;
        if (t <= 20) {
            setArm(p, leftArm, 2.9, 1.2);
            p.lean = 0.25;
            return 0.12;
        }
        if (t <= 30) {
            setArm(p, leftArm, body.shoulderAngleTo(level, leftArm, aim, 0.8), 0.0);
            p.lean = 0.65;
            body.setAgility(3.0);
            strike(level, core, body, leftArm, damage(1.3), 0.8, 0.6);
            if (t == 30) {
                Vector3d f = body.fistWorld(level, leftArm);
                if (f != null) shockwave(level, core, new Vec3(f.x, f.y, f.z), 4.0, damage(1.0), 1.0);
            }
            return 0.5;
        }
        if (t <= 46) return 0.0;
        if (t >= 66) {
            finishAction(10);
            if (mode == Mode.SLAM) stop();
        }
        return 0.05;
    }

    // ------------------------------------------------------------------ mão

    /** Comando Mão: vai até o mago e, de frente para ele, começa a estender a mão. */
    private double handTick(ServerLevel level, GolemBody body) {
        LivingEntity pl = target(level);
        Vector3d root = body.root();
        if (pl == null || !pl.isAlive() || pl.distanceToSqr(root.x, root.y, root.z) > 64 * 64) { stop(); return 0; }
        if (action != Action.NONE) return 0;
        double d = horizontal(root, pl.getX(), pl.getZ());
        leftArm = pickArm(body, pl.getX(), pl.getZ());
        double offset = Math.toDegrees(Math.atan2(SHOULDER_X * body.scale(), Math.max(d, 1)));
        float extra = (float) (leftArm ? offset : -offset);
        turnTowards(body, pl.getX(), pl.getZ(), extra);
        if (d > 11) return walkSpeed(body, pl.getX(), pl.getZ());
        if (facing(body, pl.getX(), pl.getZ(), extra) < 20 && cooldown == 0) {
            handPhase = 0;
            handOn = 0;
            startAction(Action.OFFER_HAND);
        }
        return 0;
    }

    private int climbCooldown;

    /**
     * O braço ajuda a subir: quem está encostado na mão, no braço ou na ombreira e com a borda de cima um pouco acima
     * dos pés (um degrau que não dá para subir andando) ganha um empurrãozinho para cima e para a frente, como se a
     * mão se ajeitasse embaixo dele. Assim a mão, o antebraço e o ombro viram uma escada até o ombro.
     */
    private void climbAssist(ServerLevel level, GolemBody body, LivingEntity pl) {
        if (climbCooldown > 0) { climbCooldown--; return; }
        Vector3d[] arm = body.forearmWorld(level, leftArm);
        Vector3d top = body.shoulderTopWorld(level, leftArm);
        if (arm == null || top == null) return;
        double s = body.scale();
        double half = 1.5 * s; // meia grossura do braço: o topo dele fica isso acima do eixo
        Vec3 fist = new Vec3(arm[1].x, arm[1].y + half, arm[1].z), elbow = new Vec3(arm[0].x, arm[0].y + half, arm[0].z);
        Vec3 sh = new Vec3(top.x, top.y + 0.5, top.z);
        Vec3 feet = pl.position();
        Vec3 best = null;
        double bestRise = Double.MAX_VALUE;
        Vec3[][] segs = { { fist, elbow }, { elbow, sh } };
        for (Vec3[] sg : segs) for (int i = 0; i <= 8; i++) {
            Vec3 q = sg[0].lerp(sg[1], i / 8.0);
            double rise = q.y - feet.y;
            if (rise < 0.55 || rise > 2.4) continue; // já está em cima, ou alto demais para um degrau
            if (Math.hypot(q.x - feet.x, q.z - feet.z) > 1.4 * s + 0.9) continue;
            if (rise < bestRise) { bestRise = rise; best = q; }
        }
        if (best == null || !(pl.onGround() || pl.getDeltaMovement().y <= 0.05)) return;
        Vec3 push = new Vec3(best.x - feet.x, 0, best.z - feet.z);
        if (push.lengthSqr() > 1e-4) push = push.normalize().scale(0.22);
        pl.setDeltaMovement(push.x, 0.36 + 0.1 * Math.min(bestRise, 2.0), push.z);
        pl.hurtMarked = true;
        pl.resetFallDistance();
        climbCooldown = 10;
    }

    /** A pessoa está em pé em cima do antebraço/mão? */
    private static boolean standingOnArm(ServerLevel level, GolemBody body, boolean left, LivingEntity e) {
        Vector3d[] arm = body.forearmWorld(level, left);
        if (arm == null) return false;
        Vec3 a = new Vec3(arm[0].x, arm[0].y, arm[0].z), b = new Vec3(arm[1].x, arm[1].y, arm[1].z);
        Vec3 tip = b.add(b.subtract(a).normalize().scale(1.5));
        Vec3 feet = e.position();
        Vec3 ab = tip.subtract(a);
        double k = Mth.clamp(feet.subtract(a).dot(ab) / Math.max(1e-6, ab.lengthSqr()), 0, 1);
        Vec3 c = a.add(ab.scale(k));
        double dy = feet.y - c.y;
        // em pé na mão, e não no chão do lado dela: embaixo dos pés não há bloco do mundo (só o corpo do golem)
        boolean onWorldGround = !level.getBlockState(net.minecraft.core.BlockPos.containing(feet.x, feet.y - 0.2, feet.z)).getCollisionShape(level,
                net.minecraft.core.BlockPos.containing(feet.x, feet.y - 0.2, feet.z)).isEmpty();
        double s = body.scale();
        return !onWorldGround && Math.hypot(feet.x - c.x, feet.z - c.z) < Math.max(1.6, 2.6 * s) && dy > -0.6 && dy < Math.max(2.2, 3.2 * s);
    }

    /**
     * Mão estendida: ajoelha e espalma a mão no chão bem na frente do mago (gentil, sem arremessar ninguém).
     * Quando ele sobe e fica em pé na mão, o golem levanta devagar e deixa o braço reto na altura do ombro, como
     * uma ponte até o ombro. Depois de um tempo, volta ao normal.
     */
    private double offerHandAction(ServerLevel level, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        LivingEntity pl = target(level);
        if (pl == null) { finishAction(10); stop(); return 0.05; }
        double side = leftArm ? 1 : -1;
        if (handPhase <= 1) {
            kneelToReach(p, leftArm);
            p.lean = 0.7;
            p.headPitch = 0.45;
            Vector3d r = body.root();
            Vec3 toward = new Vec3(pl.getX() - r.x, 0, pl.getZ() - r.z);
            double len = toward.length();
            Vec3 palm = len < 1e-3 ? groundAhead(body, leftArm, 7)
                    : new Vec3(pl.getX(), r.y + body.shape().feetY() + 0.5, pl.getZ()).subtract(toward.scale(Math.min(2.0, len * 0.3) / len));
            setArm(p, leftArm, body.shoulderAngleTo(level, leftArm, palm, 0.6), 0.05);
            setArm(p, !leftArm, 0.9, 0.9); // o outro braço apoia na coxa
            body.setAgility(0.8);
            if (handPhase == 0 && t > 45) handPhase = 1;
            if (handPhase == 1) {
                climbAssist(level, body, pl);
                handOn = standingOnArm(level, body, leftArm, pl) ? handOn + 1 : 0;
                if (handOn >= 12) {
                    handPhase = 2;
                    actionTick = 0;
                    level.playSound(null, r.x, r.y, r.z, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.NEUTRAL, 1.5f, 0.6f);
                    dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] alguém subiu na mão: levantando");
                }
                if (t > 45 + 500) { finishAction(10); stop(); } // ninguém subiu: desiste
            }
            return 0.07;
        }
        // levanta devagar, com o braço reto à frente na altura do ombro (ponte até o ombro), olhando para quem carrega
        // sai do ajoelhado aos poucos (de uma vez as pernas não acompanham e enroscam)
        double k = handPhase == 2 ? Math.min(1.0, t / 80.0) : 1.0;
        k = k * k * (3 - 2 * k);
        if (k < 1) {
            kneel(p, !leftArm);
            p.hipL *= 1 - k; p.hipR *= 1 - k; p.kneeL *= 1 - k; p.kneeR *= 1 - k;
            p.offset.y *= 1 - k;
            p.lean = 0.7 * (1 - k);
        }
        // o braço termina um pouco inclinado (mão mais baixa que o ombro): vira uma rampa da mão até a ombreira
        setArm(p, leftArm, 0.6 + (Math.PI / 2 - 0.3 - 0.6) * k, 0.12 * k);
        setSpread(p, leftArm, 0.2);
        climbAssist(level, body, pl);
        setArm(p, !leftArm, 0.1, 0.25);
        p.headYaw = 0.55 * side;
        body.setAgility(0.45);
        if (handPhase == 2 && t >= 100) { handPhase = 3; actionTick = 0; }
        if (handPhase == 3 && t >= 160) {
            finishAction(20);
            stop();
        }
        return handPhase == 2 ? 0.03 : 0.05;
    }

    // ------------------------------------------------------------------ locomoção

    private double walkSpeed(GolemBody body, double tx, double tz) {
        if (facing(body, tx, tz) > 60) return 0; // primeiro vira, depois anda
        return GolemConfig.WALK_SPEED.get() / 20.0 * (0.55 + 0.45 * body.scale());
    }

    private void turnTowards(GolemBody body, double tx, double tz) {
        turnTowards(body, tx, tz, 0);
    }

    /** Vira para o alvo; {@code extra} graus a mais para a direita (para alinhar um ombro). */
    private void turnTowards(GolemBody body, double tx, double tz, float extra) {
        Vector3d r = body.root();
        float want = (float) Math.toDegrees(Math.atan2(-(tx - r.x), tz - r.z)) + extra;
        float diff = Mth.wrapDegrees(want - body.yaw());
        float max = GolemConfig.TURN_SPEED.get().floatValue() / 20f;
        body.setYaw(body.yaw() + Mth.clamp(diff, -max, max));
    }

    private static double facing(GolemBody body, double tx, double tz) {
        return facing(body, tx, tz, 0);
    }

    private static double facing(GolemBody body, double tx, double tz, float extra) {
        Vector3d r = body.root();
        float want = (float) Math.toDegrees(Math.atan2(-(tx - r.x), tz - r.z)) + extra;
        return Math.abs(Mth.wrapDegrees(want - body.yaw()));
    }


    /** Coordenada lateral (+ = esquerda do golem) de um ponto. */
    private static double localX(GolemBody body, double x, double z) {
        Vector3d left = GolemMath.yaw(body.yaw()).transform(new Vector3d(1, 0, 0));
        Vector3d r = body.root();
        return (x - r.x) * left.x + (z - r.z) * left.z;
    }

    private static double horizontal(Vector3d r, double x, double z) {
        double dx = x - r.x, dz = z - r.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Anda com a raiz e acompanha a altura do chão embaixo dos pés. Não deixa a raiz fugir do corpo. */
    private int lagTicks, reformCooldown;
    private int followStreak, freeTicks, climbLog, walkBreaches;

    private double moveRoot(ServerLevel level, GolemBody body, double speed) {
        Vector3d root = body.root();
        double moved = 0;
        Vector3d torso = body.coreWorld(level);
        double lag = horizontal(root, torso.x, torso.z);
        double s = body.scale();
        double lagMax = 2.5 * Math.max(0.6, s);
        // degrau normal de ~2 blocos; preso há um tempo (buraco, barranco), ele escala até ~4,5 blocos (escala 1)
        double stepMax = (stuckTicks > 30 ? 4.5 : 2.6) * Math.max(0.5, s);
        if (speed != 0 && lag < lagMax) {
            Vector3d fwd = GolemMath.yaw(body.yaw()).transform(new Vector3d(0, 0, 1));
            double nx = root.x + fwd.x * speed, nz = root.z + fwd.z * speed;
            double ny = groundUnderFeet(level, nx, nz, body.yaw(), root.y + body.shape().feetY()) - body.shape().feetY();
            if (ny - root.y < stepMax) {
                if (ny - root.y > 2.6 * Math.max(0.5, s) && climbLog == 0) {
                    climbLog = 60;
                    dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] escalando para sair ({} blocos acima)", String.format("%.1f", ny - root.y));
                }
                root.x = nx;
                root.z = nz;
                stuckTicks = 0;
                moved = Math.abs(speed);
            } else {
                stuckTicks++;
            }
        } else if (speed > 0) {
            stuckTicks++;
        }
        if (climbLog > 0) climbLog--;
        if (moved > 0) freeTicks++;
        if (freeTicks > 100) { followStreak = 0; freeTicks = 0; }
        if (reformCooldown > 0) reformCooldown--;
        // O corpo ficou para trás (caiu num buraco, escorregou, foi empurrado): em vez de desmontar, o golem aceita
        // onde o corpo está e continua de lá (levanta e sai escalando). Desmontar e remontar fica só como último
        // recurso, se ele continuar sem conseguir acompanhar várias vezes seguidas.
        lagTicks = lag >= lagMax && body.state() == GolemBody.State.ACTIVE ? lagTicks + 1 : 0;
        if (lagTicks >= 20) {
            lagTicks = 0;
            followStreak++;
            freeTicks = 0;
            if (followStreak >= 5 && reformCooldown == 0 && !body.kind().grows()) {
                Vector3d fwd = GolemMath.yaw(body.yaw()).transform(new Vector3d(0, 0, 1));
                double nx = root.x + fwd.x * 2, nz = root.z + fwd.z * 2;
                double ny = groundUnderFeet(level, nx, nz, body.yaw(), root.y + body.shape().feetY()) - body.shape().feetY();
                body.reformAt(level, new Vector3d(nx, ny, nz));
                followStreak = 0;
                stuckTicks = 0;
                reformCooldown = 400;
                return 0;
            }
            double gy = groundUnderFeet(level, torso.x, torso.z, body.yaw(), torso.y + body.shape().feetY() + 2 * s);
            root.set(torso.x, gy - body.shape().feetY(), torso.z);
            dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] corpo ficou para trás ({} blocos): seguindo o corpo, sem desmontar ({}x)",
                    String.format("%.1f", lag), followStreak);
            return 0;
        }
        if (mode == Mode.WALK && stuckTicks > 80 + walkBreaches * 60 && walkBreaches >= 4) { // parede ou penhasco: socou e não abriu, para
            dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] andando: preso (atraso do corpo {}), parando", String.format("%.1f", lag));
            stop();
        }

        double groundRoot = groundUnderFeet(level, root.x, root.z, body.yaw(), root.y + body.shape().feetY()) - body.shape().feetY();
        if (!body.isLifted()) root.y += Mth.clamp(groundRoot - root.y, -0.8, 0.25); // cai rápido, sobe devagar (escalando)
        return moved;
    }

    private static double groundUnderFeet(ServerLevel level, double x, double z, float yaw, double nearY) {
        Quaterniond q = GolemMath.yaw(yaw);
        double[] h = new double[4];
        int i = 0;
        for (double sx : new double[]{2, -2}) {
            for (double sz : new double[]{-1, 2}) {
                Vector3d f = q.transform(new Vector3d(sx, 0, sz)).add(x, 0, z);
                h[i++] = Ground.top(level, f.x, f.z, nearY);
            }
        }
        java.util.Arrays.sort(h);
        // um tronco de árvore ou poste ao lado do pé não levanta o golem: vale o mais alto dentro de 2 blocos do mais baixo
        double best = h[0];
        for (double v : h) if (v - h[0] <= 2) best = Math.max(best, v);
        return best;
    }

    /** Passos: quadris balançam, joelho dobra na perna que vai para a frente, braços no contra-tempo. */
    private double lastGaitCos = 1;

    /** Cada vez que um pé desce no chão: som de passo pesado, poeira do chão e a câmera de quem está perto treme. */
    private void footsteps(ServerLevel level, GolemBody body, double speed) {
        double c = Math.cos(gait);
        boolean leftDown = speed > 0 && lastGaitCos > 0 && c <= 0;
        boolean rightDown = speed > 0 && lastGaitCos < 0 && c >= 0;
        lastGaitCos = speed > 0 ? c : 1;
        if (!leftDown && !rightDown) return;
        Vector3d f = body.footWorld(level, leftDown);
        if (f == null) return;
        int gy = Ground.top(level, f.x, f.z, f.y);
        BlockState ground = level.getBlockState(BlockPos.containing(f.x, gy - 1, f.z));
        boolean wood = body.kind().grows();
        level.playSound(null, f.x, gy, f.z, wood ? SoundEvents.WOOD_PLACE : SoundEvents.IRON_GOLEM_STEP, SoundSource.HOSTILE, 3.0f, 0.35f);
        level.playSound(null, f.x, gy, f.z, SoundEvents.WARDEN_STEP, SoundSource.HOSTILE, 2.5f, 0.5f);
        level.playSound(null, f.x, gy, f.z, ground.getSoundType().getStepSound(), SoundSource.HOSTILE, 2.0f, 0.5f);
        if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), f.x, gy + 0.1, f.z, 25, 1.2, 0.1, 1.2, 0.15);
        dev.aetherfall.golems.net.CameraShake.send(level, f.x, gy, f.z, 0.45f, 28f);
    }

    private void animateGait(GolemPose p, double speed) {
        if (speed <= 0) {
            gait = 0;
            return;
        }
        gait += 2 * Math.PI * speed / (5.0 * size); // um ciclo a cada ~5 blocos
        double s = Math.sin(gait), c = Math.cos(gait);
        p.hipL = 0.42 * s;
        p.hipR = -0.42 * s;
        p.kneeL = 0.15 + 0.75 * Math.max(0, c);
        p.kneeR = 0.15 + 0.75 * Math.max(0, -c);
        p.shoulderL = -0.3 * s;
        p.shoulderR = 0.3 * s;
        p.twist = 0.07 * s;
        p.lean = 0.12;
        p.offset.y = -0.35 * Math.abs(c);
    }

    private void lookAtNearestPlayer(ServerLevel level, GolemBody body, GolemPose p) {
        Vector3d r = body.root();
        Player pl = level.getNearestPlayer(r.x, r.y, r.z, 24, false);
        if (pl == null) return;
        float want = (float) Math.toDegrees(Math.atan2(-(pl.getX() - r.x), pl.getZ() - r.z));
        p.headYaw = Math.toRadians(Mth.clamp(Mth.wrapDegrees(body.yaw() - want), -50, 50));
    }

    // ------------------------------------------------------------------ golpes

    private int rising;

    private static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** Saindo do chão: agachado, curvado para a frente, com as duas mãos apoiadas no chão. */
    private static GolemPose emergePose() {
        GolemPose p = restPose();
        p.hipL = p.hipR = 1.15;
        p.kneeL = p.kneeR = 1.7;
        p.offset.y = -2.6;
        p.lean = 0.85;
        p.headPitch = 0.35;
        p.shoulderL = p.shoulderR = 0.55;
        p.elbowL = p.elbowR = 0.35;
        p.spreadL = p.spreadR = 0.25;
        return p;
    }

    private static GolemPose restPose() {
        GolemPose p = new GolemPose();
        p.elbowL = p.elbowR = 0.18;
        p.kneeL = p.kneeR = 0.08;
        p.hipL = p.hipR = 0.04;
        return p;
    }

    /** Ajoelhado: uma perna à frente com o pé no chão, o outro joelho apoiado atrás. Abaixa o corpo uns 4 blocos. */
    /**
     * Ajoelha para alcançar o chão com o braço {@code left}: a perna do OUTRO lado vai à frente (a coxa levantada não
     * fica no caminho do braço) e o braço abre um pouco para o lado, passando por fora da perna.
     */
    private static void kneelToReach(GolemPose p, boolean left) {
        kneel(p, !left);
        if (left) p.spreadL = 0.3; else p.spreadR = 0.3;
    }

    private static void kneel(GolemPose p, boolean frontLeft) {
        if (frontLeft) { p.hipL = 1.5; p.kneeL = 0.8; p.hipR = -0.3; p.kneeR = 1.27; }
        else { p.hipR = 1.5; p.kneeR = 0.8; p.hipL = -0.3; p.kneeL = 1.27; }
        p.offset.y = -2.6; // mais fundo que isso a perna de trás entraria no chão
    }

    private static void setArm(GolemPose p, boolean left, double shoulder, double elbow) {
        if (left) { p.shoulderL = shoulder; p.elbowL = elbow; }
        else { p.shoulderR = shoulder; p.elbowR = elbow; }
    }

    private @Nullable LivingEntity target(ServerLevel level) {
        return target == null ? null : (level.getEntity(target) instanceof LivingEntity le ? le : null);
    }

    /**
     * Ângulo do ombro (relativo ao tronco inclinado {@code lean}) para o braço apontar de um ombro na altura
     * {@code shoulderY} até o ponto (y, distância horizontal).
     */
    private static double aim(double shoulderY, double y, double dist, double lean) {
        return Mth.clamp(Math.atan2(Math.max(dist, 0.5), shoulderY - y) - lean, 0.0, 3.0);
    }

    /** Escolhe o golpe pelo tamanho do alvo e por quantos inimigos estão em volta. */
    private Action chooseMove(ServerLevel level, GolemCoreEntity core, GolemBody body, LivingEntity t) {
        Vector3d r = body.root();
        double groundY = r.y + body.shape().feetY();
        long around = enemiesAround(level, core, new Vec3(r.x, groundY, r.z), 11).size();
        double d = horizontal(r, t.getX(), t.getZ());
        if (forced != null) return forced;
        if (projectiles.holdingClub()) return d > 20 ? Action.THROW_ROCK : Action.CLUB; // com a clava: bate, ou arremessa ela
        if (t instanceof GolemCoreEntity g && g.getBody() != null) return chooseAgainstGolem(body, g.getBody(), t, d);
        if (d > 16 && noThrowTicks == 0) {
            // longe: arranca um pedregulho do chão ou arremessa o próprio antebraço (que volta a crescer)
            if (++throwStreak > 3) {
                // de longe só arremessando a luta não acaba (e o golem pequeno erra muito): para e vai corpo a corpo
                throwStreak = 0;
                noThrowTicks = 260;
                dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] chega de arremessar: indo para cima");
            } else {
                boolean arm = throwsDone % 2 == 1 && body.isWhole(leftArmFor(body, t) ? GolemBlueprint.Part.FOREARM_LEFT : GolemBlueprint.Part.FOREARM_RIGHT);
            return arm ? Action.THROW_ARM : Action.THROW_ROCK;
            }
        }
        if (d < 12 * body.scale() && (around >= 3 || attacks % 4 == 3)) return Action.SPIN;
        if (attacks % 3 == 1 && clubCooldown == 0) return Action.GRAB_CLUB; // de vez em quando arranca uma árvore ou um pilar
        double bottom = t.getY() - groundY, top = bottom + t.getBbHeight();
        double s = body.scale();
        // alvo da altura do peito/ombro dele (golem pequeno contra zumbi, ou contra algo do tamanho dele): soco direcionado
        if (top >= 3.5 * s && bottom < 6.0 * s && t.getBbHeight() < 10 * s && attacks % 3 != 2) return Action.JAB;
        if (top < 5.5 * s && d < 7.5 * s) return Action.STOMP;    // pequeno e colado nos pés: pisão
        if (top < 5.5 * s) return attacks % 3 == 2 ? Action.HAMMER : Action.SMASH; // pequeno: os dois braços no chão (às vezes um só)
        if (t.getBbHeight() >= 10 * s || bottom > 7 * s) return attacks % 2 == 0 ? Action.JAB : Action.UPPERCUT; // grande ou alto: de baixo para cima
        return Action.JAB;                                  // do tamanho dele: soco reto
    }

    /**
     * Contra outro golem: socos no peito (onde está o núcleo), gancho para desequilibrar, giratório de vez em quando;
     * se o outro já está no chão sem pernas, pancada dupla e martelada em cima dele; longe, pedra ou o próprio braço.
     */
    private Action chooseAgainstGolem(GolemBody body, GolemBody other, LivingEntity t, double d) {
        if (d > 18 * Math.max(0.6, body.scale()) && noThrowTicks == 0) {
            if (++throwStreak > 3) {
                // de longe só arremessando a luta não acaba (e o golem pequeno erra muito): para e vai corpo a corpo
                throwStreak = 0;
                noThrowTicks = 260;
                dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] chega de arremessar: indo para cima");
            } else {
                boolean arm = throwsDone % 2 == 1 && body.isWhole(leftArmFor(body, t) ? GolemBlueprint.Part.FOREARM_LEFT : GolemBlueprint.Part.FOREARM_RIGHT);
            return arm ? Action.THROW_ARM : Action.THROW_ROCK;
            }
        }
        if (attacks % 5 == 4 && clubCooldown == 0) return Action.GRAB_CLUB;
        if (other.isCrippled() || other.state() == GolemBody.State.SLEEPING) return attacks % 2 == 0 ? Action.SMASH : Action.HAMMER;
        if (d < 12 && attacks % 4 == 3) return Action.SPIN;
        return attacks % 3 == 2 ? Action.UPPERCUT : Action.JAB;
    }

    private double reach(Action a) {
        return switch (a) {
            case HAMMER -> 8.5;
            case SMASH -> 8.0;
            case UPPERCUT -> 6.5;
            case SPIN -> 9.5;
            case STOMP -> 4.5;
            case THROW_ROCK, THROW_ARM -> 45.0;
            case GRAB_CLUB -> 30.0;
            case CLUB -> projectiles.holdingClub() ? 13.0 : 9.0; // arma comprida: bate de mais longe
            case SWIPE -> 9.0;
            case POUND -> 9.5;
            default -> 8.0;
        };
    }

    /**
     * Soco direcionado: o golem mira com o corpo todo. Agacha (dobra os joelhos) quando o alvo está abaixo do ombro,
     * estica o corpo quando está acima, inclina e gira o tronco para o lado do alvo, e o braço aponta do ombro de
     * verdade até o centro do alvo. Assim acerta um bicho do tamanho do joelho, alguém na altura do peito ou um
     * golem maior que ele, sem sempre socar para baixo.
     */
    private double jab(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        double s = body.scale();
        LivingEntity tg = target(level);
        Vector3d r = body.root();
        // quanto o alvo está abaixo (negativo) ou acima do ombro, em "blocos do golem grande"
        double shoulderY = r.y + 4.0 * s;
        Vec3 aimAt = tg == null ? null : tg instanceof GolemCoreEntity g ? golemAim(level, g) : GolemCombat.centerOf(level, tg);
        double dy = aimAt == null ? 0 : (aimAt.y - shoulderY) / s;
        double crouch = Mth.clamp(dy * 0.45, -3.2, 0.6);     // agacha até 3,2 blocos (escala 1), sobe na ponta do pé até 0,6
        double bend = Mth.clamp(-crouch * 0.28, 0, 0.9);      // dobra de quadril/joelho para o agachamento
        double leanAim = Mth.clamp(-dy * 0.05, -0.25, 0.45);  // alvo baixo: inclina para frente; alto: para trás
        // giro do tronco na direção do alvo (o golem vira devagar: completa o resto com a cintura)
        double yawErr = 0;
        if (aimAt != null) {
            double want = Math.atan2(-(aimAt.x - r.x), aimAt.z - r.z);
            yawErr = Mth.wrapDegrees(Math.toDegrees(want) - body.yaw());
            yawErr = Mth.clamp(Math.toRadians(yawErr), -0.5, 0.5);
        }
        if (t <= 18) { // puxa
            setArm(p, leftArm, -0.7, 1.7);
            p.twist = 0.45 * side + yawErr * 0.5;
            p.lean = -0.05 + leanAim * 0.5;
            p.offset.y = -0.6 + crouch * 0.7;
            p.hipL = p.hipR = bend * 0.8; p.kneeL = p.kneeR = bend;
            if (leftArm) { p.hipR += 0.35; p.kneeR += 0.4; } else { p.hipL += 0.35; p.kneeL += 0.4; }
            return 0.14;
        }
        if (t <= 30) { // soco
            double fallback = aimAt == null ? Math.PI / 2 : aim(shoulderY + crouch * s, aimAt.y, horizontal(r, aimAt.x, aimAt.z), 0.25 + leanAim);
            double pitch = aimAt == null ? fallback : body.shoulderAngleTo(level, leftArm, aimAt, fallback);
            setArm(p, leftArm, pitch, 0.0);
            if (aimAt != null) {
                // alvo no meio: gira a cintura e fecha o braço para dentro (o corpo todo ajuda, não só o braço)
                double[] rc = reachCenter(body, leftArm, aimAt);
                p.twist = Mth.clamp(rc[0], -0.9, 0.9);
                setSpread(p, leftArm, rc[1]);
            } else p.twist = -0.4 * side + yawErr;
            p.lean = 0.25 + leanAim;
            p.offset.y = -0.8 + crouch;
            p.hipL = p.hipR = bend * 0.8; p.kneeL = p.kneeR = bend;
            if (leftArm) { p.hipL += 0.45; p.kneeL += 0.35; p.hipR -= 0.25; } else { p.hipR += 0.45; p.kneeR += 0.35; p.hipL -= 0.25; }
            body.setAgility(3.0);
            if (t == 21 && aimAt != null) dev.aetherfall.golems.AetherGolems.LOGGER.info(
                    "[golem] soco direcionado: alvo {} blocos {} do ombro, agacha {} gira {}°",
                    String.format("%.1f", Math.abs(dy * s)), dy < 0 ? "abaixo" : "acima", String.format("%.1f", -crouch * s),
                    String.format("%.0f", Math.toDegrees(yawErr)));
            if (t > 20) strike(level, core, body, leftArm, damage(1.0), 1.6, 0.4);
            return 0.5;
        }
        if (t <= 38) { // fica esticado um instante (ainda acerta quem encostar no punho)
            strike(level, core, body, leftArm, damage(1.0), 1.6, 0.4);
            p.offset.y = -0.8 + crouch;
            return 0.0;
        }
        if (t >= 56) finishAction(8);
        return 0.09;
    }

    /**
     * Para o braço alcançar um alvo que está no meio, na frente do peito (e não do lado do ombro): quanto girar a
     * cintura (o ombro do braço que bate vai para a frente e para o meio) e quanto fechar o braço para dentro.
     * Devolve {giro, abertura}. Se o alvo já está na frente do ombro, quase não gira.
     */
    /**
     * Onde socar outro golem: alto, em pontos que doem — cabeça, peito, ombros e cotovelos (as juntas soltam o braço).
     * Muda a cada golpe.
     */
    private Vec3 golemAim(ServerLevel level, GolemCoreEntity g) {
        GolemBody ob = g.getBody();
        Vec3 chest = GolemCombat.centerOf(level, g);
        if (ob == null) return chest;
        java.util.List<Vec3> spots = new java.util.ArrayList<>();
        spots.add(chest.add(0, 1.5 * ob.scale(), 0));       // peito alto
        spots.add(chest.add(0, 5.0 * ob.scale(), 0));       // cabeça
        for (GolemBody.Joint j : ob.joints(level)) {
            String n = j.part().name();
            if (n.startsWith("UPPER_ARM") || n.startsWith("FOREARM") || n.equals("HEAD")) spots.add(new Vec3(j.at().x, j.at().y, j.at().z));
        }
        return spots.get(Math.floorMod(attacks * 7 + 3, spots.size()));
    }

    private static double[] reachCenter(GolemBody body, boolean left, Vec3 at) {
        Vector3d r = body.root();
        double s = body.scale(), side = left ? 1 : -1;
        Vector3d loc = new Quaterniond(GolemMath.yaw(body.yaw())).conjugate().transform(new Vector3d(at.x - r.x, 0, at.z - r.z));
        double sx = side * 5.5 * s;
        double fwd = Math.max(loc.z, 1.5 * s);
        double need = (sx - loc.x) * side; // > 0: o alvo está para dentro do ombro
        double twist = -side * Mth.clamp(Math.atan2(need, fwd + 3 * s), -0.3, 0.8);
        double shX = sx * Math.cos(twist), shZ = -sx * Math.sin(twist);
        double rem = (shX - loc.x) * side;
        double spread = -Mth.clamp(Math.atan2(rem, Math.max(2 * s, loc.z - shZ)), -0.3, 0.6);
        return new double[]{twist, spread};
    }

    /** Martelo: ergue o braço, ajoelha e desce o punho no chão em cima do alvo; fica travado e levanta devagar. */
    private double hammer(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        if (t <= 24) { // ergue
            setArm(p, leftArm, 2.9, 1.3);
            setArm(p, !leftArm, 0.3, 0.4);
            p.twist = 0.25 * side;
            p.lean = -0.18;
            p.offset.y = 0.2;
            return 0.12;
        }
        if (t <= 34) { // desce ajoelhando
            LivingEntity tg = target(level);
            Vector3d r = body.root();
            double lean = 0.6;
            double pitch = 0.6;
            // mira do ombro de verdade até o alvo no chão (o braço todo vai junto, sem dobrar o cotovelo)
            if (tg != null) pitch = body.shoulderAngleTo(level, leftArm, new Vec3(tg.getX(), tg.getY() + 0.5, tg.getZ()), aim(r.y - 4.0, tg.getY(), horizontal(r, tg.getX(), tg.getZ()), lean));
            kneelToReach(p, leftArm);
            setArm(p, leftArm, pitch, 0.0);
            setArm(p, !leftArm, 0.9, 0.9); // o outro braço apoia na coxa
            p.twist = -0.2 * side;
            if (tg != null) {
                double[] rc = reachCenter(body, leftArm, tg.position());
                p.twist = Mth.clamp(rc[0], -0.9, 0.9);
                setSpread(p, leftArm, rc[1]);
            }
            p.lean = lean;
            body.setAgility(2.6);
            strike(level, core, body, leftArm, damage(1.3), 0.8, 0.6);
            if (t == 34) {
                Vector3d f = body.fistWorld(level, leftArm);
                if (f != null) {
                    if (tg != null) dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] martelo: punho {} alvo {} dist {}",
                            f, tg.position(), Math.sqrt(tg.distanceToSqr(f.x, f.y, f.z)));
                    // o punho bate no chão: onda de choque onde ele caiu (pega o alvo pequeno mesmo se o braço passou do lado)
                    shockwave(level, core, new Vec3(f.x, f.y, f.z), 4.0, damage(1.0), 0.9);
                }
            }
            return 0.5;
        }
        if (t <= 62) return 0.0;         // travado no chão
        if (t >= 105) finishAction(10);  // levanta devagar
        return 0.04;
    }

    /** Gancho de baixo para cima, para alvos maiores ou no alto. */
    private double uppercut(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        if (t <= 20) { // agacha com o braço baixo e para trás
            setArm(p, leftArm, -0.5, 1.4);
            p.twist = 0.35 * side;
            p.lean = 0.25;
            p.offset.y = -1.8;
            p.hipL = p.hipR = 0.55;
            p.kneeL = p.kneeR = 0.95;
            return 0.14;
        }
        if (t <= 32) { // sobe com tudo
            LivingEntity tg = target(level);
            Vector3d r = body.root();
            double pitch = 2.5;
            if (tg != null) pitch = Math.max(1.9, aim(r.y + 4.5, tg.getY() + tg.getBbHeight() * 0.6, horizontal(r, tg.getX(), tg.getZ()), -0.2));
            setArm(p, leftArm, pitch, 0.35);
            p.twist = -0.35 * side;
            p.lean = -0.2;
            p.offset.y = 0.4;
            body.setAgility(3.0);
            if (t > 23) strike(level, core, body, leftArm, damage(1.25), 0.6, 1.3);
            return 0.5;
        }
        if (t <= 40) {
            strike(level, core, body, leftArm, damage(1.25), 0.6, 1.3);
            return 0.0;
        }
        if (t >= 60) finishAction(10);
        return 0.08;
    }

    /**
     * Golpe giratório: agacha, abre os braços (mais baixos se os inimigos forem pequenos), torce o tronco, gira o
     * corpo inteiro uma volta e fica meio tonto. Acerta quem estiver no círculo que os braços varrem.
     */
    private double spin(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        LivingEntity tg = target(level);
        Vector3d r = body.root();
        double groundY = r.y + body.shape().feetY();
        boolean low = tg == null || tg.getY() + tg.getBbHeight() - groundY < 6;
        p.spreadL = p.spreadR = low ? 0.75 : 1.35;
        setArm(p, true, low ? 0.35 : 0.25, 0.1);
        setArm(p, false, low ? 0.35 : 0.25, 0.1);
        p.hipL = p.hipR = low ? 1.0 : 0.35;
        p.kneeL = p.kneeR = low ? 1.8 : 0.55;
        p.offset.y = low ? -3.2 : -1.0;
        p.lean = low ? 0.25 : 0.0;
        if (t <= 26) { // abre os braços e torce
            p.twist = 0.9;
            return 0.12;
        }
        if (t <= 56) { // gira: 360° em 30 ticks
            body.setYaw(body.yaw() - 12f);
            p.twist = -0.3;
            body.setAgility(3.2);
            strike(level, core, body, true, damage(0.8), 1.8, 0.5);
            strike(level, core, body, false, damage(0.8), 1.8, 0.5);
            sweepCircle(level, core, body, low ? 3.0 : 5.0, 13.5, damage(0.8));
            return 0.35;
        }
        // tonto: braços caem e o tronco balança
        p.spreadL = p.spreadR = 0.3;
        setArm(p, true, 0.1, 0.3);
        setArm(p, false, 0.1, 0.3);
        p.twist = 0.15 * Math.sin(t * 0.3);
        p.lean = 0.15;
        if (t >= 90) finishAction(30);
        return 0.07;
    }

    /** Durante o giro: quem estiver no anel varrido pelos braços, na direção de um dos braços agora, apanha. */
    private void sweepCircle(ServerLevel level, GolemCoreEntity core, GolemBody body, double inner, double outer, float damage) {
        Vector3d r = body.root();
        Vec3 c = new Vec3(r.x, r.y + body.shape().feetY(), r.z);
        for (LivingEntity e : enemiesAround(level, core, c, outer)) {
            if (hit.contains(e.getUUID())) continue;
            double d = horizontal(r, e.getX(), e.getZ());
            if (d < inner || d > outer || e.getY() - c.y > 9) continue;
            float bearing = (float) Math.toDegrees(Math.atan2(-(e.getX() - r.x), e.getZ() - r.z));
            // os braços apontam para os lados (yaw ± 90°)
            float a = Math.abs(Mth.wrapDegrees(bearing - (body.yaw() + 90)));
            float b = Math.abs(Mth.wrapDegrees(bearing - (body.yaw() - 90)));
            if (Math.min(a, b) > 16) continue;
            hit.add(e.getUUID());
            if (e.hurt(level.damageSources().mobAttack(core), damage)) {
                Vec3 away = e.position().subtract(c).multiply(1, 0, 1).normalize().scale(1.8);
                e.push(away.x, 0.5, away.z);
                e.hurtMarked = true;
                level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 1.5f, 0.6f);
                level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + 1, e.getZ(), 20, 0.5, 0.5, 0.5, 0.3);
            }
        }
    }

    /**
     * Golpe no chão (comando): ergue os dois braços, ajoelha e desce com tudo. Fica travado uns segundos com os braços
     * apoiados no chão (dá para subir correndo por eles) e levanta devagar.
     */
    private double slamGround(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        if (t <= 32) { // ergue os dois braços bem alto
            setArm(p, true, 3.0, 0.5);
            setArm(p, false, 3.0, 0.5);
            p.spreadL = p.spreadR = 0.05;
            p.lean = -0.2;
            p.offset.y = 0.3;
            return 0.1;
        }
        kneel(p, true);
        p.lean = 0.75;
        setArm(p, true, 0.2, 0.1);
        setArm(p, false, 0.2, 0.1);
        p.spreadL = p.spreadR = 0.0;
        p.headPitch = 0.3;
        if (t <= 42) {
            body.setAgility(2.6);
            if (t == 42) impact(level, core, body);
            return 0.5;
        }
        if (t <= 105) return 0.25; // travado, braços como rampa
        if (t >= 175) {
            finishAction(20);
            if (mode == Mode.SLAM) stop();
        }
        // levantando devagar: a pose volta ao descanso aos poucos
        GolemPose rest = restPose();
        p.set(rest);
        body.setAgility(0.6);
        return 0.035;
    }

    /** Ponto no chão à frente do ombro do braço {@code left}, a {@code dist} blocos. */
    private static Vec3 groundAhead(GolemBody body, boolean left, double dist) {
        Vector3d r = body.root();
        Vector3d o = GolemMath.yaw(body.yaw()).transform(new Vector3d(left ? SHOULDER_X * body.scale() : -SHOULDER_X * body.scale(), 0, dist));
        return new Vec3(r.x + o.x, r.y + body.shape().feetY() + 0.5, r.z + o.z);
    }

    private static boolean leftArmFor(GolemBody body, LivingEntity t) {
        return localX(body, t.getX(), t.getZ()) >= 0;
    }

    /** Onde o golem segura o que vai arremessar: um pouco além do punho do braço da vez. */
    private @Nullable Vector3d holdPoint(ServerLevel level, GolemBody body) {
        if (!projectiles.holding()) return null;
        Vector3d[] arm = body.forearmWorld(level, leftArm);
        if (arm == null) return null;
        Vector3d dir = new Vector3d(arm[1]).sub(arm[0]);
        if (dir.lengthSquared() < 1e-6) return arm[1];
        return dir.normalize().mul(2.2).add(arm[1]);
    }

    /**
     * Pancada dupla: ergue os dois braços bem alto, joga o corpo para a frente agachando de pernas abertas e desce os
     * dois braços juntos no alvo — PUM. Fica um instante travado lá embaixo e levanta devagar.
     */
    private boolean smashLanded;
    private int smashAt = 48;

    private double smash(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        LivingEntity tg = target(level);
        if (t <= 26) { // ergue os dois braços e abre as pernas
            smashLanded = false;
            smashAt = 48;
            setArm(p, true, 3.0, 0.4);
            setArm(p, false, 3.0, 0.4);
            p.spreadL = p.spreadR = 0.1;
            p.lean = -0.25;
            p.hipSpreadL = p.hipSpreadR = 0.22;
            p.offset.y = 0.2;
            return 0.1;
        }
        // "prancha": o tronco deita quase na horizontal por cima das pernas bem abertas e dobradas,
        // uma perna um pouco mais à frente que a outra, e os braços esticados até o chão lá na frente
        p.hipSpreadL = p.hipSpreadR = 0.38;
        setLeg(p, leftArm, 1.1, 1.85);
        setLeg(p, !leftArm, 0.9, 1.6);
        p.offset.y = -2.8;
        p.offset.z = 0.6;
        p.lean = 1.2;
        p.headPitch = -0.75; // a cabeça levanta para olhar o alvo, com o corpo deitado
        p.spreadL = p.spreadR = 0.12;
        Vec3 aimAt = tg != null ? new Vec3(tg.getX(), tg.getY() + 0.5, tg.getZ()) : groundAhead(body, true, 9);
        setArm(p, true, body.shoulderAngleTo(level, true, aimAt, 0.6), 0.0);
        setArm(p, false, body.shoulderAngleTo(level, false, aimAt, 0.6), 0.0);
        if (t <= 48 && !smashLanded) { // desce com tudo até os punhos chegarem no chão
            body.setAgility(3.0);
            strike(level, core, body, true, damage(1.3), 1.0, 0.8);
            strike(level, core, body, false, damage(1.3), 1.0, 0.8);
            Vector3d a = body.fistWorld(level, true), b = body.fistWorld(level, false);
            Vector3d lowFist = a == null ? b : b == null ? a : (a.y < b.y ? a : b);
            double groundY = lowFist == null ? body.root().y + body.shape().feetY()
                    : Ground.top(level, lowFist.x, lowFist.z, lowFist.y);
            double low = lowFist == null ? 99 : lowFist.y - groundY;
            if (t >= 32 && (low < 2.5 || t == 48)) {
                smashLanded = true;
                smashAt = t;
                Vec3 c = a != null && b != null ? new Vec3((a.x + b.x) / 2, groundY, (a.z + b.z) / 2) : aimAt;
                shockwave(level, core, c, 5.5, damage(1.4), 1.6);
                groundCrack(level, c, 5.0);
                level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 0.7f, 0.35f);
                level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2f, 0.5f);
                dev.aetherfall.golems.net.CameraShake.send(level, c.x, c.y, c.z, 1.4f, 48f);
                if (tg != null) dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] pancada dupla t={} altura dos punhos {} dist ao alvo {}",
                        t, String.format("%.1f", low), String.format("%.1f", Math.hypot(c.x - tg.getX(), c.z - tg.getZ())));
            }
            return 0.5;
        }
        if (t <= smashAt + 30) return 0.0; // travado lá embaixo
        if (t >= smashAt + 82) { smashLanded = false; finishAction(12); } // levanta devagar
        GolemPose rest = restPose();
        p.set(rest);
        body.setAgility(0.6);
        return 0.035;
    }

    /** Pisão: levanta o pé (passando o peso para a outra perna), segura e pisa com tudo. */
    private boolean stompLanded;

    private double stomp(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        // braços bem abertos e um pouco à frente, cotovelos dobrados, para equilibrar o peso
        setArm(p, true, 0.6, 0.7);
        setArm(p, false, 0.6, 0.7);
        p.spreadL = p.spreadR = 0.75;
        if (t <= 22) { // sobe o joelho bem alto, o tronco vem por cima da perna
            stompLanded = false;
            setLeg(p, leftArm, 1.65, 1.9);
            setLeg(p, !leftArm, 0.25, 0.45);
            p.offset.x = -1.0 * side;
            p.offset.y = -0.4;
            p.lean = 0.35;
            p.twist = 0.15 * side;
            p.headPitch = 0.2;
            return 0.11;
        }
        if (t <= 30) return 0.0; // segura lá em cima
        if (t <= 44 && !stompLanded) { // pisa com tudo, jogando o peso em cima, até o pé chegar no chão
            setLeg(p, leftArm, 0.45, 0.55);
            setLeg(p, !leftArm, 0.3, 0.75);
            p.hipSpreadL = p.hipSpreadR = 0.15;
            p.offset.y = -1.4;
            p.lean = 0.5;
            p.headPitch = 0.35;
            body.setAgility(3.2);
            Vector3d f = body.footWorld(level, leftArm);
            double low = f == null ? 0 : f.y - Ground.top(level, f.x, f.z, f.y);
            if (t >= 33 && (low < 1.6 || t == 44)) {
                stompLanded = true;
                if (f != null) {
                    Vec3 at = new Vec3(f.x, f.y, f.z);
                    shockwave(level, core, at, 4.5, damage(1.2), 1.3);
                    groundCrack(level, at, 3.5);
                    level.playSound(null, f.x, f.y, f.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 0.6f, 0.4f);
                }
                actionTick = 36;
            }
            return 0.6;
        }
        if (t <= 48) { // fica um instante agachado em cima do pé
            setLeg(p, leftArm, 0.45, 0.55);
            setLeg(p, !leftArm, 0.3, 0.75);
            p.hipSpreadL = p.hipSpreadR = 0.15;
            p.offset.y = -1.4;
            p.lean = 0.5;
            return 0.0;
        }
        if (t >= 72) finishAction(12);
        return 0.06;
    }

    /** O chão racha: lascas de terreno voando em anel e brasas saindo das rachaduras. */
    private static void groundCrack(ServerLevel level, Vec3 c, double radius) {
        int gy = Ground.top(level, c.x, c.z, c.y);
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI * 2 / 14 + level.random.nextDouble() * 0.3;
            double r = radius * (0.4 + level.random.nextDouble() * 0.6);
            double x = c.x + Math.cos(a) * r, z = c.z + Math.sin(a) * r;
            BlockState g = level.getBlockState(BlockPos.containing(x, gy - 1, z));
            if (!g.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, g), x, gy + 0.3, z, 12, 0.4, 0.3, 0.4, 0.35);
            level.sendParticles(ParticleTypes.LAVA, x, gy + 0.1, z, 1, 0.2, 0, 0.2, 0);
        }
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, gy + 0.5, c.z, 10, radius * 0.4, 0.2, radius * 0.4, 0.02);
        level.playSound(null, c.x, gy, c.z, SoundEvents.DEEPSLATE_BREAK, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    private static void setLeg(GolemPose p, boolean left, double hip, double knee) {
        if (left) { p.hipL = hip; p.kneeL = knee; }
        else { p.hipR = hip; p.kneeR = knee; }
    }

    /**
     * Arremesso de pedregulho: ajoelha, põe a mão no chão, arranca um bloco de terreno, levanta com ele acima da
     * cabeça e arremessa no alvo.
     */
    private double throwRock(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        if (t <= 24) { // ajoelha com a mão no chão
            kneelToReach(p, leftArm);
            p.lean = 0.8;
            setArm(p, leftArm, body.shoulderAngleTo(level, leftArm, groundAhead(body, leftArm, 7), 0.3), 0.1);
            setArm(p, !leftArm, 0.9, 0.9);
            if (t == 24) {
                Vector3d f = body.fistWorld(level, leftArm);
                boolean ok = projectiles.holding() || (f != null && projectiles.ripBoulder(level, body, new Vec3(f.x, f.y - 1, f.z)));
                if (!ok) {
                    // terreno ruim para arrancar pedra: não fica ajoelhando de novo e de novo, vai a pé
                    noThrowTicks = 300;
                    dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] não achou pedra para arrancar: indo a pé");
                    finishAction(10);
                    return 0.1;
                }
            }
            return 0.12;
        }
        if (t <= 58) { // levanta com o pedregulho acima da cabeça
            setArm(p, leftArm, 3.0, 1.0);
            setArm(p, !leftArm, 0.4, 0.4);
            p.twist = 0.3 * side;
            p.lean = -0.15;
            return 0.07;
        }
        if (t <= 66) { // arremessa
            setArm(p, leftArm, 1.2, 0.0);
            p.twist = -0.45 * side;
            p.lean = 0.35;
            body.setAgility(3.0);
            if (t == 62) {
                LivingEntity tg = target(level);
                if (tg != null) projectiles.throwAt(level, tg); else projectiles.drop();
                throwsDone++;
            }
            return 0.5;
        }
        if (t >= 90) finishAction(20);
        return 0.08;
    }

    /**
     * Arranca uma árvore (ou, sem árvore perto, um pilar de terreno): ajoelha, enfia a mão no chão, puxa e levanta
     * com ela na mão. Depois disso os golpes viram pancadas de clava.
     */
    private double grabClub(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        if (t <= 22) {
            kneelToReach(p, leftArm);
            p.lean = 0.8;
            setArm(p, leftArm, body.shoulderAngleTo(level, leftArm, groundAhead(body, leftArm, 7), 0.35), 0.1);
            setArm(p, !leftArm, 0.8, 0.8);
            if (t == 22) {
                Vector3d f = body.fistWorld(level, leftArm);
                Vector3d r = body.root();
                // procura uma árvore em volta do golem (o mais perto da mão); a física puxa ela até a mão
                boolean ok = f != null && projectiles.uprootClub(level, body, new Vec3(f.x, r.y + body.shape().feetY(), f.z),
                        new Vec3(f.x, f.y - 1, f.z), 16.0);
                clubCooldown = 200;
                if (!ok) { finishAction(10); return 0.1; }
                dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] arrancou uma clava");
            }
            return 0.12;
        }
        if (t <= 34) return 0.0; // fazendo força
        if (t <= 60) { // levanta puxando
            setArm(p, leftArm, 1.6, 0.3);
            p.lean = -0.1;
            body.setAgility(0.8);
            return 0.06;
        }
        if (t >= 70) finishAction(8);
        setArm(p, leftArm, 1.2, 0.5);
        return 0.08;
    }

    /** Pancada de clava: ergue por cima da cabeça e desce com tudo; a ponta bate no chão. */
    private double clubSwing(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        // contra outro golem (e uma vez sim, outra não contra o resto): golpe de lado, na altura do peito
        if (actionTick == 0) sideSwingNow = target(level) instanceof GolemCoreEntity || attacks % 2 == 1;
        if (sideSwingNow) return sideSwing(level, core, body, p);
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        LivingEntity tg = target(level);
        if (t == 1) clubLanded = false;
        if (t <= 24) { // ergue o braço à frente e para cima: a arma (atravessada na mão) fica em pé, para trás
            setArm(p, leftArm, 2.1, 0.3);
            setArm(p, !leftArm, 0.6, 0.5);
            p.twist = 0.25 * side;
            p.lean = -0.2;
            return 0.1;
        }
        if (t <= 44) { // desce
            double dist = tg == null ? 10 : Math.max(2, horizontal(body.root(), tg.getX(), tg.getZ()) - 4);
            // depois que a arma bate no chão o braço para ali (não atravessa o chão)
            // desce o braço até quase reto para baixo, inclinando o corpo: a arma passa por cima e a cabeça cai à frente
            if (!clubLanded) clubAngle = 2.1 - 1.85 * Math.min(1.0, (t - 24) / 16.0);
            setArm(p, leftArm, clubAngle, 0.0);
            p.twist = -0.2 * side;
            p.lean = 0.65;
            p.offset.y = -1.2 * body.scale();
            body.setAgility(3.0);
            Vec3[] seg = projectiles.clubSegment(level);
            if (seg != null) {
                sweep(level, core, seg[0], seg[1], damage(1.7), 1.8, 0.7);
                breakBlocks(level, core, body, seg[1], 3.5, 4);
                breakBlocks(level, core, body, seg[0].add(seg[1]).scale(0.5), 2.4, 2);
                // o impacto é onde a arma encosta no chão de verdade: o bloco mais baixo dela (cabeça do martelo,
                // ponta da espada, copa da árvore), sem empurrar o golpe para cima do alvo
                Vec3 lowest = projectiles.lowestPoint(level);
                if (lowest == null) lowest = seg[1].y < seg[0].y ? seg[1] : seg[0];
                // a arma bateu no corpo de outro golem antes do chão: para ali e o golpe é ali
                if (!clubLanded && touchesOtherGolem(level, core, seg[1], 1.6 * Math.max(0.6, size))) {
                    clubLanded = true;
                    GolemCombat.hitGolems(level, core, target, seg[1], 3.5 * size, 1.6, seg[1].subtract(seg[0]), damage(1.7), hit);
                    projectiles.clubSwung();
                }
                int gy = Ground.top(level, lowest.x, lowest.z, lowest.y + 1);
                double low = lowest.y - gy;
                if (!clubLanded && (low < 0.8 || t == 44)) {
                    clubLanded = true;
                    Vec3 hitAt = new Vec3(lowest.x, gy, lowest.z);
                    shockwave(level, core, hitAt, 5.0, damage(1.2), 1.4);
                    if (tg != null) dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] clava bateu t={}: cabo {} ponta {} alvo {}", t, seg[0], seg[1], tg.position());
                    projectiles.clubSwung();
                }
            }
            return 0.55;
        }
        if (t <= 56) return 0.0; // pesada: fica um instante com a clava no chão
        if (t >= 76) {
            finishAction(10);
            if (projectiles.clubSwings() >= projectiles.clubBreakAt()) { // a clava se parte (a arma de pedra some)
                projectiles.drop();
                level.playSound(null, body.root().x, body.root().y, body.root().z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.5f, 0.6f);
            }
        }
        return 0.05;
    }

    private boolean sideSwingNow;
    private double sideK;

    /**
     * Golpe de lado com a arma: abre o braço para fora girando a cintura para trás, e varre na frente do corpo na
     * altura do peito do outro. Se a arma bate no corpo de um golem, para ali (empurra, não atravessa).
     */
    private double sideSwing(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        LivingEntity tg = target(level);
        if (t == 1) { clubLanded = false; sideK = 0; }
        if (t <= 20) { // abre para trás
            setArm(p, leftArm, 0.5, 0.25);
            setSpread(p, leftArm, 0.9);
            setArm(p, !leftArm, 0.5, 0.6);
            p.twist = 0.7 * side;
            p.lean = -0.05;
            return 0.1;
        }
        if (t <= 38) { // varre
            if (!clubLanded) sideK = Math.min(1.0, (t - 20) / 16.0);
            setArm(p, leftArm, 0.6, 0.2);
            setSpread(p, leftArm, 0.9 - 1.3 * sideK);
            p.twist = (0.7 - 1.6 * sideK) * side;
            p.lean = 0.2;
            body.setAgility(3.0);
            Vec3[] seg = projectiles.clubSegment(level);
            if (seg != null) {
                sweep(level, core, seg[0], seg[1], damage(1.6), 2.2, 0.4);
                Vec3 mid = seg[0].add(seg[1]).scale(0.5);
                double r = 1.8 * Math.max(0.6, size);
                if (!clubLanded && (touchesOtherGolem(level, core, seg[1], r) || touchesOtherGolem(level, core, mid, r))) {
                    clubLanded = true;
                    Vec3 at = touchesOtherGolem(level, core, seg[1], r) ? seg[1] : mid;
                    Vec3 dir = tg != null ? tg.position().subtract(at) : seg[1].subtract(seg[0]);
                    GolemCombat.hitGolems(level, core, target, at, 3.5 * size, 1.6, new Vec3(dir.x, 0, dir.z), damage(1.7), hit);
                    projectiles.clubSwung();
                    dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] golpe de lado acertou o outro golem em {}", at);
                }
                breakBlocks(level, core, body, seg[1], 2.4, 2);
            }
            return 0.5;
        }
        if (t <= 50) return 0.0;
        if (t >= 64) {
            finishAction(10);
            if (projectiles.clubSwings() >= projectiles.clubBreakAt()) {
                projectiles.drop();
                level.playSound(null, body.root().x, body.root().y, body.root().z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.5f, 0.6f);
            }
        }
        return 0.06;
    }

    /** Arremessa o próprio antebraço: puxa o braço para trás, gira e solta. O antebraço volta a crescer. */
    private double throwArm(ServerLevel level, GolemCoreEntity core, GolemBody body, GolemPose p) {
        int t = ++actionTick;
        double side = leftArm ? 1 : -1;
        if (t <= 20) {
            setArm(p, leftArm, -0.9, 0.3);
            p.twist = 0.5 * side;
            p.lean = -0.1;
            return 0.12;
        }
        if (t <= 28) {
            setArm(p, leftArm, 2.0, 0.0);
            p.twist = -0.5 * side;
            p.lean = 0.3;
            body.setAgility(3.2);
            if (t == 25) {
                LivingEntity tg = target(level);
                var part = leftArm ? GolemBlueprint.Part.FOREARM_LEFT : GolemBlueprint.Part.FOREARM_RIGHT;
                GolemBody.Detached d = tg == null ? null : body.detachPart(part);
                if (d != null) {
                    projectiles.holdBodyPart(d);
                    projectiles.throwAt(level, tg);
                    level.playSound(null, body.root().x, body.root().y, body.root().z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 2.0f, 0.5f);
                }
                throwsDone++;
            }
            return 0.5;
        }
        if (t >= 50) finishAction(25);
        return 0.08;
    }

    /**
     * Trinca/quebra os blocos que o golpe tocou em volta de {@code at}: cada bloco uma vez por golpe, no máximo
     * {@code max} por tick, e nunca o chão onde o golem pisa (só o que está acima dele: paredes, árvores).
     */
    private static final int MAX_BLOCKS_PER_HIT = 6;

    private void breakBlocks(ServerLevel level, GolemCoreEntity core, GolemBody body, Vec3 at, double radius, int max) {
        // só o que está acima do chão: a primeira camada acima do piso onde ele pisa também fica (degrau de grama, borda)
        int floorTop = (int) Math.round(body.root().y + body.shape().feetY()) + 1;
        java.util.List<BlockPos> touched = new java.util.ArrayList<>();
        int r = (int) Math.ceil(radius);
        BlockPos c = BlockPos.containing(at);
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (q.getY() < floorTop || blocksHit.contains(q)) continue;
            if (Vec3.atCenterOf(q).distanceToSqr(at) > radius * radius) continue;
            BlockState bs = level.getBlockState(q);
            if (bs.isAir() || bs.getCollisionShape(level, q).isEmpty()) continue;
            touched.add(q.immutable());
        }
        touched.sort(java.util.Comparator.comparingDouble(q -> Vec3.atCenterOf(q).distanceToSqr(at)));
        // no máximo uns poucos blocos por golpe inteiro (não abre um buraco grande)
        int room = Math.max(0, MAX_BLOCKS_PER_HIT - blocksHit.size());
        for (int i = 0; i < Math.min(Math.min(max, room), touched.size()); i++) {
            blocksHit.add(touched.get(i));
            String name = level.getBlockState(touched.get(i)).getBlock().getName().getString();
            boolean broke = BlockDamage.hit(level, core, touched.get(i), 1.0f);
            dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] golpe em {}: {}", name, broke ? "quebrou" : "trincou");
        }
    }

    /** Ângulo de ombro em que o braço parou ao bater no corpo de outro golem (NaN = não bateu). */
    private double armBlock = Double.NaN;

    /** O ponto encosta no corpo de outro golem (vivo, que não é este)? */
    private static boolean touchesOtherGolem(ServerLevel level, GolemCoreEntity core, Vec3 p, double r) {
        for (GolemCoreEntity o : level.getEntitiesOfClass(GolemCoreEntity.class, new AABB(p, p).inflate(24))) {
            if (o == core || o.getBody() == null) continue;
            if (o.getBody().touches(level, p, r)) return true;
        }
        return false;
    }

    private void finishAction(int cd) {
        armBlock = Double.NaN;
        action = Action.NONE;
        actionGuard = 0;
        cooldown = cd;
        hit.clear(); blocksHit.clear();
    }

    private float damage(double mult) {
        // golem menor bate mais fraco (a força cresce mais rápido que a altura)
        return (float) (GolemConfig.PUNCH_DAMAGE.get() * mult * Math.max(0.2, Math.pow(size, 1.3)));
    }

    /** Testa o antebraço contra os inimigos; cada um só leva um golpe por ataque. */
    private void strike(ServerLevel level, GolemCoreEntity core, GolemBody body, boolean left, float damage, double push, double up) {
        Vector3d[] arm = body.forearmWorld(level, left);
        if (arm == null) return;
        Vec3 a = new Vec3(arm[0].x, arm[0].y, arm[0].z), b = new Vec3(arm[1].x, arm[1].y, arm[1].z);
        // a ponta da mão fica além do centro do punho: é ela que encosta primeiro
        Vec3 tip = b.add(b.subtract(a).normalize().scale(1.8 * size));
        if (Double.isNaN(armBlock) && touchesOtherGolem(level, core, tip, 1.3 * Math.max(0.6, size))) {
            // encostou: trava o braço onde ele está de verdade agora (o golpe vira empurrão no outro)
            armBlock = body.shoulderAngleTo(level, left, b, left ? body.pose().shoulderL : body.pose().shoulderR);
            dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] punho encostou no outro golem: o braço para");
        }
        breakBlocks(level, core, body, tip, 2.6 * size, size < 0.6 ? 1 : 3);
        // a mão tem uns 3 blocos de largura: o que estiver a até 3,5 do centro dela está encostado
        breakBlocks(level, core, body, b, 3.5 * size, size < 0.6 ? 1 : 3);
        if (sweep(level, core, a, b, damage, push, up)) {
            level.sendParticles(ParticleTypes.CRIT, b.x, b.y, b.z, 25, 0.8, 0.8, 0.8, 0.3);
        }
        // golem contra golem: o punho arranca blocos do corpo do outro (uma vez por golpe)
        GolemCombat.hitGolems(level, core, target, tip, 3.0 * size, size, b.subtract(a), damage, hit);
    }

    private java.util.List<LivingEntity> enemiesAround(ServerLevel level, GolemCoreEntity core, Vec3 at, double r) {
        Entity owner = SummonManager.getOwner(core);
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, 16, r), e -> {
            if (e == core || e == owner || e instanceof GolemCoreEntity || !e.isAlive()) return false;
            if (owner != null && SummonManager.getOwner(e) == owner) return false;
            if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) return false;
            return e.getUUID().equals(target) || e instanceof net.minecraft.world.entity.monster.Enemy
                    || (e instanceof net.minecraft.world.entity.Mob m && owner instanceof LivingEntity o && m.getTarget() == o);
        });
    }

    /** Dano em quem o segmento do antebraço (a→b) tocar, com folga de 1,5 bloco. */
    private boolean sweep(ServerLevel level, GolemCoreEntity core, Vec3 a, Vec3 b, float damage, double push, double up) {
        Entity owner = SummonManager.getOwner(core);
        AABB box = new AABB(a, b).inflate(Math.max(0.9, 2.5 * size));
        boolean any = false;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e == core || e == owner || e instanceof GolemCoreEntity || hit.contains(e.getUUID())) continue;
            if (owner != null && SummonManager.getOwner(e) == owner) continue;
            AABB eb = e.getBoundingBox().inflate(2.0);
            Vec3 c = eb.getCenter();
            Vec3 ab = b.subtract(a);
            double k = Mth.clamp(c.subtract(a).dot(ab) / Math.max(1e-6, ab.lengthSqr()), 0, 1);
            Vec3 closest = a.add(ab.scale(k));
            if (!eb.contains(closest)) continue;
            hit.add(e.getUUID());
            if (e.hurt(level.damageSources().mobAttack(core), damage)) {
                Vec3 away = e.position().subtract(a).multiply(1, 0, 1);
                if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
                away = away.normalize().scale(push);
                e.push(away.x, up, away.z);
                e.hurtMarked = true;
                any = true;
            }
        }
        if (any) {
            level.playSound(null, b.x, b.y, b.z, SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 1.5f, 0.6f);
            level.playSound(null, b.x, b.y, b.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.8f, 0.5f);
        }
        return any;
    }

    /** Pequena onda de choque onde o punho bateu no chão. */
    private void shockwave(ServerLevel level, GolemCoreEntity core, Vec3 c, double radius, float damage, double push) {
        int gy = Ground.top(level, c.x, c.z, c.y);
        if (c.y - gy > 6) return; // nem chegou perto do chão
        BlockState ground = level.getBlockState(BlockPos.containing(c.x, gy - 1, c.z));
        Vec3 at = new Vec3(c.x, gy, c.z);
        if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.2, at.z, 50, 1.5, 0.2, 1.5, 0.2);
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.3, at.z, 15, 1.5, 0.1, 1.5, 0.03);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0f, 0.8f);
        dev.aetherfall.golems.net.CameraShake.send(level, at.x, at.y, at.z, 0.9f, 40f);
        GroundShatter.burst(level, at, 0.8, 7.0, 1.0f);
        crackFloor(level, at, 1.6);
        hitAround(level, core, at, radius, damage, push, 0.6);
    }

    private void impact(ServerLevel level, GolemCoreEntity core, GolemBody body) {
        Vector3d a = body.fistWorld(level, true), b = body.fistWorld(level, false);
        Vec3 c;
        if (a != null && b != null) c = new Vec3((a.x + b.x) / 2, Math.min(a.y, b.y), (a.z + b.z) / 2);
        else if (a != null || b != null) { Vector3d f = a != null ? a : b; c = new Vec3(f.x, f.y, f.z); }
        else c = new Vec3(point.x, point.y, point.z);

        BlockPos groundPos = BlockPos.containing(c.x, Ground.top(level, c.x, c.z, c.y) - 1, c.z);
        BlockState ground = level.getBlockState(groundPos);
        Vec3 at = new Vec3(c.x, groundPos.getY() + 1, c.z);
        if (!ground.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.2, at.z, 120, 2.5, 0.3, 2.5, 0.25);
        }
        dev.aetherfall.golems.net.CameraShake.send(level, at.x, at.y, at.z, 1.4f, 48f);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.5, at.z, 4, 1.5, 0.2, 1.5, 0);
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.3, at.z, 40, 3, 0.1, 3, 0.05);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2.0f, 0.6f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.5f, 0.5f);
        GroundShatter.burst(level, at, 1.0, 7.0, 1.2f);
        crackFloor(level, at, 2.0);
        hitAround(level, core, at, 4.5, GolemConfig.SLAM_DAMAGE.get().floatValue(), 0.6, 0.9);
    }

    /** O chão embaixo do impacto fica trincado (só trinca, nunca quebra: nada de cratera). */
    private static void crackFloor(ServerLevel level, Vec3 at, double radius) {
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > radius * radius) continue;
                int x = Mth.floor(at.x) + dx, z = Mth.floor(at.z) + dz;
                int y = Ground.top(level, x, z, at.y) - 1;
                BlockDamage.crackOnly(level, new BlockPos(x, y, z), 1.0f);
            }
    }

    /** Dano em quem estiver perto do golpe (nunca no dono nem nas coisas dele). */
    private void hitAround(ServerLevel level, GolemCoreEntity core, Vec3 at, double radius, float damage, double push, double up) {
        Entity owner = SummonManager.getOwner(core);
        boolean any = false;
        java.util.Set<LivingEntity> struck = new java.util.HashSet<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius))) {
            if (e == core || e == owner || e instanceof GolemCoreEntity) continue;
            if (owner != null && SummonManager.getOwner(e) == owner) continue;
            if (e.distanceToSqr(at) > radius * radius) continue;
            if (e.hurt(level.damageSources().mobAttack(core), damage)) {
                Vec3 away = e.position().subtract(at).multiply(1, 0, 1);
                if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
                away = away.normalize().scale(push);
                e.push(away.x, up, away.z);
                e.hurtMarked = true;
                struck.add(e);
                any = true;
            }
        }
        GolemCombat.hitGolems(level, core, target, at, Math.min(radius, 4.0), 1.3, new Vec3(0, 1, 0), damage, hit);
        // tranco: quem estava perto e não foi atingido é empurrado para longe
        ImpactPush.push(level, core, at, Math.min(radius, 5), 7.0, 0.45 + push * 0.25, struck);
        if (any) level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 1.5f, 0.6f);
    }

    // ------------------------------------------------------------------ salvar

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("mode", mode.name());
        if (target != null) tag.putUUID("target", target);
        tag.putDouble("px", point.x); tag.putDouble("py", point.y); tag.putDouble("pz", point.z);
        tag.putDouble("dx", walkDir.x); tag.putDouble("dz", walkDir.z);
        return tag;
    }

    public void load(CompoundTag tag) {
        try { mode = Mode.valueOf(tag.getString("mode")); } catch (IllegalArgumentException e) { mode = Mode.IDLE; }
        target = tag.hasUUID("target") ? tag.getUUID("target") : null;
        point.set(tag.getDouble("px"), tag.getDouble("py"), tag.getDouble("pz"));
        walkDir.set(tag.getDouble("dx"), 0, tag.getDouble("dz"));
    }
}
