package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.golem.GolemBlueprint.Part;
import dev.aetherfall.golems.physics.GolemMath;
import dev.aetherfall.golems.physics.SablePhysics;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.*;

/**
 * O corpo do golem: as partes (cada uma um corpo físico do Sable com blocos de verdade), os blocos que
 * estão voando até ele e os "músculos" que seguram cada parte na pose certa.
 * <p>
 * Os blocos do corpo não têm vida própria: são blocos normais dentro do Sable. Fogo, explosões e o resto
 * agem neles como em qualquer bloco. Este código só confere o que ainda existe e reage a isso.
 */
public class GolemBody {

    public enum State { ASSEMBLING, ACTIVE, SLEEPING, COLLAPSING }

    /** Uma parte do corpo em jogo. */
    static final class PartState {
        final Part part;
        final GolemShape.Geo geo;
        @Nullable UUID subLevel;
        /** Voxels já colocados no corpo, com o bloco esperado. */
        final Map<BlockPos, BlockState> filled = new HashMap<>();
        /** Voxels com um bloco a caminho. */
        final Set<BlockPos> assigned = new HashSet<>();
        final Set<Long> chunks = new HashSet<>();

        PartState(Part part, GolemShape.Geo geo) { this.part = part; this.geo = geo; }

        double integrity() { return filled.size() / (double) geo.voxels.size(); }

        boolean touchesFilled(BlockPos voxel) {
            for (Direction d : Direction.values()) if (filled.containsKey(voxel.relative(d))) return true;
            return false;
        }

        boolean touchesFilledOrAssigned(BlockPos voxel) {
            for (Direction d : Direction.values()) {
                BlockPos n = voxel.relative(d);
                if (filled.containsKey(n) || assigned.contains(n)) return true;
            }
            return false;
        }
    }

    /** Bloco arrancado do terreno a caminho do seu lugar no corpo. */
    static final class FlyingBlock {
        /** Corpo físico (só blocos antigos, de antes da 0.2.4); os novos voam como efeito visual, sem física. */
        @Nullable UUID subLevel;
        /** Onde o bloco visual está agora (centro do bloco). */
        Vector3d pos;
        /** Block Display que mostra o bloco voando. */
        @Nullable UUID display;
        BlockState state;
        Part part;
        BlockPos voxel;
        Vector3d origin;
        int age;
    }

    private State state = State.ASSEMBLING;
    private GolemKind kind = GolemKind.STONE;
    /** Madeira do golem da natureza (oak, spruce, birch…). */
    private String wood = "oak";
    private final Vector3d root = new Vector3d();
    private float yaw;
    private final EnumMap<Part, PartState> parts = new EnumMap<>(Part.class);
    private final List<FlyingBlock> flying = new ArrayList<>();
    private final Deque<BlockPos> candidates = new ArrayDeque<>();
    private int rescanCooldown;
    private int collapseTimer;
    /** Depois de carregar o mundo, os corpos do Sable podem demorar a aparecer: não dar nada por perdido antes disso. */
    private int graceTicks;
    /** Pose atual do esqueleto (o cérebro muda, os músculos seguem). */
    private final GolemPose pose = new GolemPose();
    /** Tamanho do golem (1 = o grande de sempre) e a forma nesse tamanho. */
    final GolemShape shape;
    /** Multiplica a velocidade e a força dos músculos (golpes rápidos). */
    private double agility = 1.0;
    /** Ticks desde que acordou: a força volta aos poucos. */
    private int wakeTicks = 1000;

    public GolemBody() {
        this(1.0);
    }

    public GolemBody(double scale) {
        this.shape = GolemShape.of(scale);
        for (Part p : Part.values()) parts.put(p, new PartState(p, shape.geo(p)));
    }

    public GolemBody(Vector3d root, float yaw) { this(root, yaw, 1.0); }

    public GolemBody(Vector3d root, float yaw, double scale) {
        this(scale);
        this.root.set(root);
        this.yaw = yaw;
    }

    public State state() { return state; }
    public GolemKind kind() { return kind; }
    public void setKind(GolemKind kind) { this.kind = kind; }
    public void setWood(String wood) { this.wood = wood; }
    public Vector3d root() { return root; }
    public float yaw() { return yaw; }
    public void setYaw(float yaw) { this.yaw = yaw; }
    public GolemPose pose() { return pose; }
    public void setAgility(double agility) { this.agility = agility; }

    public boolean isAwake() { return state == State.ACTIVE || state == State.ASSEMBLING; }

    /** As duas pernas sustentam? (sem isso ele não anda: rasteja e luta com o que sobrou) */
    public boolean isStanding() {
        return legHolds(Part.THIGH_LEFT, Part.SHIN_LEFT) && legHolds(Part.THIGH_RIGHT, Part.SHIN_RIGHT);
    }

    /** Quantas pernas ainda sustentam (0, 1 ou 2). */
    public int legsHolding() {
        return (legHolds(Part.THIGH_LEFT, Part.SHIN_LEFT) ? 1 : 0) + (legHolds(Part.THIGH_RIGHT, Part.SHIN_RIGHT) ? 1 : 0);
    }

    /** Montado mas sem as pernas inteiras: luta "como o Homem-Areia", com o tronco e os braços que sobraram. */
    public boolean isCrippled() { return state == State.ACTIVE && !isStanding(); }

    /** O antebraço (a "mão" que bate) existe? */
    public boolean hasForearm(boolean left) {
        PartState ps = parts.get(left ? Part.FOREARM_LEFT : Part.FOREARM_RIGHT);
        return ps.subLevel != null && ps.integrity() > 0.25;
    }

    /** Fração dos blocos do tronco que ainda existem (o tronco guarda o núcleo). */
    public double torsoIntegrity() { return parts.get(Part.TORSO).integrity(); }

    // ---------------------------------------------------------------- regeneração

    /** Ticks em que a regeneração está suprimida (Zoltraak: a magia corrói o que o golem tenta repor). */
    private int suppressTicks;
    /** Blocos que podem ser repostos agora (a regeneração depois de montado é limitada por segundo). */
    private double regenBudget;
    /** Remontando depois de se desfazer (destravar, explodir): repõe só o que a regeneração deixa. */
    private boolean reformed;

    public void suppressRegen(int ticks) { suppressTicks = Math.max(suppressTicks, ticks); }
    public boolean regenSuppressed() { return suppressTicks > 0; }
    public int suppressTicks() { return suppressTicks; }

    // ---------------------------------------------------------------- golpes no corpo

    /** Centro no mundo de cada bloco do corpo (parte, voxel, posição). */
    public record VoxelAt(PartState ps, BlockPos voxel, Vector3d w) {}

    /** Algum bloco do corpo está a até {@code r} de {@code p}? (para o punho de outro golem parar ao encostar) */
    public boolean touches(ServerLevel level, net.minecraft.world.phys.Vec3 p, double r) {
        if (state == State.COLLAPSING) return false;
        for (VoxelAt va : voxelsWorld(level)) if (va.w.distanceSquared(p.x, p.y, p.z) <= r * r) return true;
        return false;
    }

    public List<VoxelAt> voxelsWorld(ServerLevel level) {
        List<VoxelAt> out = new ArrayList<>();
        for (PartState ps : parts.values()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub == null) continue;
            for (BlockPos v : ps.filled.keySet()) out.add(new VoxelAt(ps, v, SablePhysics.worldPoint(sub, v.subtract(ps.geo.anchor))));
        }
        return out;
    }

    /**
     * Distância ao longo do raio (origem {@code o}, direção unitária {@code d}) até o primeiro bloco do corpo, ou -1.
     * Usado para mirar num golem (comando de ataque, Zoltraak).
     */
    public double rayHit(ServerLevel level, net.minecraft.world.phys.Vec3 o, net.minecraft.world.phys.Vec3 d, double max) {
        if (state == State.COLLAPSING) return -1;
        double best = -1;
        for (VoxelAt va : voxelsWorld(level)) {
            double rx = va.w.x - o.x, ry = va.w.y - o.y, rz = va.w.z - o.z;
            double t = rx * d.x + ry * d.y + rz * d.z;
            if (t < 0 || t > max) continue;
            double perp2 = rx * rx + ry * ry + rz * rz - t * t;
            if (perp2 > 0.9 * 0.9) continue; // meia diagonal do cubo: um raio que atravessa o corpo sempre passa perto de algum centro
            double hit = t - 0.5;
            if (best < 0 || hit < best) best = Math.max(0, hit);
        }
        return best;
    }

    /**
     * Arranca blocos do corpo perto de {@code c} (golpe de outro golem, magia): no máximo {@code max}, os mais perto
     * primeiro. {@code annihilate}: os blocos somem (Zoltraak); senão caem como entulho. {@code knock}: tranco
     * (blocos/s) na parte atingida. Devolve quantos saíram.
     */
    public int damageAt(ServerLevel level, net.minecraft.world.phys.Vec3 c, double radius, int max, boolean annihilate,
                        @Nullable Vector3d knock) {
        List<VoxelAt> near = new ArrayList<>();
        for (VoxelAt va : voxelsWorld(level)) {
            if (va.w.distanceSquared(c.x, c.y, c.z) <= radius * radius) near.add(va);
        }
        near.sort(Comparator.comparingDouble(va -> va.w.distanceSquared(c.x, c.y, c.z)));
        return removeVoxels(level, near.subList(0, Math.min(max, near.size())), annihilate, knock);
    }

    /** Arranca os blocos do corpo a até {@code radius} do segmento de raio [tFrom, tTo] (o feixe do Zoltraak). */
    public int eraseAlongRay(ServerLevel level, net.minecraft.world.phys.Vec3 o, net.minecraft.world.phys.Vec3 d,
                             double tFrom, double tTo, double radius) {
        List<VoxelAt> hit = new ArrayList<>();
        for (VoxelAt va : voxelsWorld(level)) {
            double rx = va.w.x - o.x, ry = va.w.y - o.y, rz = va.w.z - o.z;
            double t = rx * d.x + ry * d.y + rz * d.z;
            if (t < tFrom - 0.6 || t > tTo) continue;
            if (rx * rx + ry * ry + rz * rz - t * t <= radius * radius) hit.add(va);
        }
        Vector3d knock = new Vector3d(d.x, d.y, d.z).mul(3.0);
        return removeVoxels(level, hit, true, knock);
    }

    private int removeVoxels(ServerLevel level, List<VoxelAt> list, boolean annihilate, @Nullable Vector3d knock) {
        int n = 0;
        Set<PartState> knocked = new HashSet<>();
        for (VoxelAt va : list) {
            ServerSubLevel sub = SablePhysics.get(level, va.ps.subLevel);
            if (sub == null) continue;
            BlockPos off = va.voxel.subtract(va.ps.geo.anchor);
            BlockState bs = SablePhysics.getBlock(sub, off);
            SablePhysics.removeBlock(sub, off);
            va.ps.filled.remove(va.voxel);
            n++;
            if (bs.isAir()) continue;
            if (annihilate) {
                // a matéria é apagada: só sobra um brilho
                level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.85f, 0.75f, 1f), 1.4f),
                        va.w.x, va.w.y, va.w.z, 3, 0.3, 0.3, 0.3, 0);
                if (n % 3 == 0) level.sendParticles(ParticleTypes.END_ROD, va.w.x, va.w.y, va.w.z, 1, 0.2, 0.2, 0.2, 0.05);
            } else {
                level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, bs), va.w.x, va.w.y, va.w.z, 8, 0.4, 0.4, 0.4, 0.1);
                if (!kind.vanishes()) dropRubble(level, va.w, bs);
            }
            if (knock != null && knocked.add(va.ps)) {
                SablePhysics.push(level, sub, knock, new Vector3d(knock.z, 0, -knock.x).mul(0.08));
            }
        }
        for (PartState ps : knocked) if (ps.filled.isEmpty()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub != null) SablePhysics.remove(sub);
            ps.subLevel = null;
            ps.chunks.clear();
        }
        if (n > 0) {
            rescanCooldown = 0; // os blocos que caíram podem ser puxados de volta (se a regeneração deixar)
            candidates.clear();
        }
        return n;
    }

    /** Um bloco arrancado do corpo cai como bloco de verdade (se houver espaço) ou vira item. */
    private static void dropRubble(ServerLevel level, Vector3d at, BlockState bs) {
        BlockPos p = BlockPos.containing(at.x, at.y, at.z);
        if (level.getBlockState(p).isAir() && !SablePhysics.isInPlotGrid(level, p) && bs.isSolid()) {
            net.minecraft.world.entity.item.FallingBlockEntity.fall(level, p, bs);
        } else if (level.random.nextInt(3) == 0) {
            Block.dropResources(bs, level, p);
        }
    }

    /** Onde uma criatura está em relação ao corpo: fora, em pé em cima, ou dentro (enfiada num buraco do corpo). */
    public enum Contact { NONE, ON, IN }

    public Contact contactOf(ServerLevel level, net.minecraft.world.entity.Entity e) {
        if (state != State.ACTIVE) return Contact.NONE;
        net.minecraft.world.phys.AABB box = e.getBoundingBox();
        double fx = e.getX(), fy = box.minY, fz = e.getZ();
        net.minecraft.world.phys.Vec3 c = box.getCenter();
        int around = 0;
        boolean on = false;
        for (VoxelAt va : voxelsWorld(level)) {
            double dx = va.w.x - c.x, dy = va.w.y - c.y, dz = va.w.z - c.z;
            if (dx * dx + dy * dy + dz * dz < 1.7 * 1.7) around++;
            // pisar no pé (canela) não é "subir nele": só do joelho para cima
            if (!(va.ps.part == Part.SHIN_LEFT || va.ps.part == Part.SHIN_RIGHT)
                    && Math.abs(va.w.x - fx) < 1.0 && Math.abs(va.w.z - fz) < 1.0) {
                double above = fy - (va.w.y + 0.5);
                if (above > -0.45 && above < 1.0) on = true;
            }
        }
        if (around >= 7) return Contact.IN;
        return on ? Contact.ON : Contact.NONE;
    }

    /** Teste: arranca todos os blocos das pernas (como se tivessem sido destruídas). */
    public int debugBreakLegs(ServerLevel level) {
        List<VoxelAt> legs = new ArrayList<>();
        for (VoxelAt va : voxelsWorld(level)) if (va.ps.part.isLeg()) legs.add(va);
        return removeVoxels(level, legs, false, null);
    }

    /** Explode em blocos que voam e se remonta no mesmo lugar (para tirar alguém de dentro dele). */
    public boolean burstAndReform(ServerLevel level) {
        if (state != State.ACTIVE || kind.grows()) return false;
        reformAt(level, new Vector3d(root));
        return true;
    }

    // ---------------------------------------------------------------- preso pela levitação

    private @Nullable UUID heldSub;
    private int heldTicks, liftedTicks;

    /** A magia de levitação está segurando esta parte (chamado todo tick enquanto segura): os músculos dela param. */
    public void hold(UUID sub, boolean lifted) {
        heldSub = sub;
        heldTicks = 3;
        if (lifted) liftedTicks = 3;
    }

    public boolean isHeld() { return heldTicks > 0; }

    /** Erguido inteiro (golem pequeno): os pés não procuram o chão. */
    public boolean isLifted() { return liftedTicks > 0; }

    public @Nullable Part heldPart() {
        if (heldTicks <= 0 || heldSub == null) return null;
        for (PartState ps : parts.values()) if (heldSub.equals(ps.subLevel)) return ps.part;
        return null;
    }

    /** Massa do golem inteiro (soma das partes, na unidade do Sable). */
    public double totalMass(ServerLevel level) {
        double m = 0;
        for (PartState ps : parts.values()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub != null) m += sub.getMassTracker().getMass();
        }
        return m;
    }

    public boolean ownsSubLevel(UUID id) {
        for (PartState ps : parts.values()) if (id.equals(ps.subLevel)) return true;
        return false;
    }

    /** Dorme: os músculos desligam e ele desaba num monte de blocos. Não gasta mana. */
    public void sleep(ServerLevel level) {
        if (!isAwake()) return;
        state = State.SLEEPING;
        releaseNoContact();
        for (FlyingBlock fb : flying) { // o que estava voando cai onde estiver
            parts.get(fb.part).assigned.remove(fb.voxel);
            endFlying(level, fb, true);
        }
        flying.clear();
        pose.set(new GolemPose());
        level.playSound(null, root.x, root.y, root.z, SoundEvents.IRON_GOLEM_DEATH, SoundSource.HOSTILE, 1.5f, 0.5f);
    }

    // ---------------------------------------------------------------- caído

    /** Distância (blocos) e ângulo (graus) entre o tronco de verdade e onde ele deveria estar, no último tick. */
    private double torsoDrift, torsoTilt;
    private int fallenTicks, fallenCooldown;
    private boolean standUpRequested;

    /**
     * Com as pernas inteiras, mas o tronco longe de onde deveria (tombou, ficou preso embaixo de algo, foi
     * arremessado), por uns 3 segundos seguidos: recomeça a pose a partir de onde o corpo está, com força baixa
     * subindo aos poucos, e pede ao cérebro a animação de levantar.
     */
    private void checkFallen(ServerLevel level) {
        if (fallenCooldown > 0) { fallenCooldown--; return; } // ainda levantando da última vez
        if (state != State.ACTIVE || !isStanding()) { fallenTicks = 0; return; }
        if (torsoDrift > 4.0 || torsoTilt > 60) fallenTicks++;
        else fallenTicks = Math.max(0, fallenTicks - 2);
        if (fallenTicks < 60) return;
        fallenTicks = 0;
        fallenCooldown = 160;
        PartState torso = parts.get(Part.TORSO);
        ServerSubLevel sub = SablePhysics.get(level, torso.subLevel);
        if (sub == null) return;
        Vector3d c = new Vector3d(SablePhysics.pose(sub).position());
        root.set(c.x, Ground.top(level, c.x, c.z, c.y) - shape.feetY(), c.z);
        wakeTicks = 0;
        standUpRequested = true;
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] caído (tronco a {} blocos / {}° do lugar): levantando",
                String.format("%.1f", torsoDrift), String.format("%.0f", torsoTilt));
    }

    private int limpTicks;

    /** Teste: músculos desligados por um tempo e um empurrão de lado em tudo (o golem tomba). */
    public void debugKnockDown(ServerLevel level) {
        limpTicks = 50;
        Vector3d side = GolemMath.yaw(yaw).transform(new Vector3d(9, 4, 0));
        Vector3d spin = GolemMath.yaw(yaw).transform(new Vector3d(0, 0, -3));
        for (PartState ps : parts.values()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub != null) SablePhysics.push(level, sub, side, spin);
        }
    }

    /** Diagnóstico: quanto o tronco está fora do lugar. */
    public String debugTorso() { return String.format("tronco %.1f blocos / %.0f°", torsoDrift, torsoTilt); }

    /** Erro de cada parte no último tick {blocos, graus} e onde o centro dela deveria estar (rotação, centro de massa). */
    private final java.util.EnumMap<Part, double[]> partErr = new java.util.EnumMap<>(Part.class);
    private final java.util.EnumMap<Part, GolemPose.Xf> partIdeal = new java.util.EnumMap<>(Part.class);
    private int tangledTicks;
    private boolean busy;

    /** O cérebro avisa a cada tick se está no meio de um golpe (aí não confere enrosco). */
    public void setBusy(boolean busy) { this.busy = busy; }
    /** Quando cada parte foi solta (para largar de vez a que prende de novo e de novo). */
    private final java.util.EnumMap<Part, java.util.List<Long>> untangleTimes = new java.util.EnumMap<>(Part.class);

    /**
     * Larga uma parte presa: os blocos dela voltam ao mundo onde ela está (o golem da natureza vira folhas) e a
     * parte some do corpo. A montagem normal puxa blocos novos e faz uma parte nova no lugar certo.
     */
    private void abandonPart(ServerLevel level, PartState ps, ServerSubLevel sub) {
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> en : ps.filled.entrySet()) {
            BlockPos off = en.getKey().subtract(ps.geo.anchor);
            BlockState bs = SablePhysics.getBlock(sub, off);
            if (bs.isAir()) continue;
            Vector3d w = SablePhysics.worldPoint(sub, off);
            if (kind.vanishes()) {
                if (n++ % 3 == 0) level.sendParticles(ParticleTypes.CHERRY_LEAVES, w.x, w.y, w.z, 3, 0.4, 0.4, 0.4, 0.02);
            } else {
                returnToWorld(level, w, bs);
            }
        }
        returnPlayerBlocks(level, ps, sub);
        SablePhysics.remove(sub);
        ps.subLevel = null;
        ps.filled.clear();
        ps.assigned.clear();
        ps.chunks.clear();
        untangleTimes.remove(ps.part);
        rescanCooldown = 0; // procura blocos para a parte nova já
        candidates.clear();
    }

    private static boolean tangled(double[] e, double scale) {
        return e[0] > 3.0 * scale || e[1] > 30 * scale;
    }

    /**
     * As partes são corpos de verdade e batem umas nas outras: depois de um tombo, um braço pode ficar preso
     * embaixo do tronco, uma perna enganchada na outra, e os músculos ficam brigando com a colisão para sempre
     * (o golem fica torto, ou um braço fica girando/tremendo). Se alguma parte fica longe do lugar por 5 s seguidos,
     * as partes que estão fora do lugar se soltam e voltam para a pose, com uma nuvem de poeira.
     */
    private void checkTangled(ServerLevel level) {
        // levantando de um tombo: espera terminar antes de achar que está enroscado
        // golpes põem o corpo longe da pose de propósito (e o punho no chão não chega aonde pediu): só confere parado ou andando
        if (state != State.ACTIVE || !isStanding() || limpTicks > 0 || fallenCooldown > 0 || busy || heldTicks > 0) { tangledTicks = 0; return; }
        boolean any = false;
        for (double[] e : partErr.values()) if (tangled(e, 1.0)) { any = true; break; }
        tangledTicks = any ? tangledTicks + 1 : Math.max(0, tangledTicks - 3);
        if (tangledTicks < 40) return;
        tangledTicks = 0;
        StringBuilder log = new StringBuilder();
        for (PartState ps : parts.values()) {
            double[] e = partErr.get(ps.part);
            GolemPose.Xf ideal = partIdeal.get(ps.part);
            if (e == null || ideal == null || !tangled(e, 0.5)) continue;
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub == null) continue;
            Vector3d from = new Vector3d(SablePhysics.pose(sub).position());
            // o tronco guarda o núcleo: nunca é largado, só volta para o lugar
            java.util.List<Long> recent = untangleTimes.computeIfAbsent(ps.part, k -> new java.util.ArrayList<>());
            recent.removeIf(tt -> level.getGameTime() - tt > 1200);
            if (ps.part != Part.TORSO && (e[0] > 12 || (recent.size() >= 2 && e[0] > 5.0 * scale()))) { // só torta no lugar: endireita, não larga
                // ficou para trás de vez (ou já foi solta há pouco e prendeu de novo): larga essa parte e faz outra
                abandonPart(level, ps, sub);
                log.append(String.format(" %s abandonada(%.1f/%.0f°)", ps.part, e[0], e[1]));
                continue;
            }
            recent.add(level.getGameTime());
            SablePhysics.teleport(level, sub, ideal.t(), ideal.q());
            SablePhysics.drive(level, sub, new Vector3d(), 1e6, new Vector3d(), 1e6); // para parado
            for (Vector3d p : new Vector3d[]{from, ideal.t()}) {
                level.sendParticles(ParticleTypes.POOF, p.x, p.y, p.z, 12, 0.8, 0.8, 0.8, 0.02);
                level.sendParticles(ParticleTypes.CLOUD, p.x, p.y, p.z, 6, 0.6, 0.6, 0.6, 0.01);
            }
            log.append(String.format(" %s(%.1f/%.0f°)", ps.part, e[0], e[1]));
        }
        if (!log.isEmpty()) {
            level.playSound(null, root.x, root.y, root.z, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 1.5f, 0.6f);
            dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] partes enroscadas, soltando:{}", log);
        }
    }

    /** Juntas que desligam a colisão entre cada par de partes (chave: os dois UUIDs). */
    private final Map<String, dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle> noContact = new java.util.HashMap<>();

    /** Garante que nenhuma parte colide com outra do mesmo golem (refeito quando uma parte é trocada). */
    private @Nullable UUID heldNoContact;

    /** O que o golem segura (pedra, árvore) também não bate no corpo dele: senão empurra o antebraço para fora do cotovelo. */
    public void setHeld(@Nullable UUID held) {
        if (java.util.Objects.equals(held, heldNoContact)) return;
        heldNoContact = held;
        syncPending = true;
    }

    private boolean syncPending;

    private void syncNoContact(ServerLevel level) {
        syncPending = false;
        java.util.List<ServerSubLevel> subs = new java.util.ArrayList<>();
        for (PartState ps : parts.values()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub != null && !sub.isRemoved()) subs.add(sub);
        }
        ServerSubLevel held = SablePhysics.get(level, heldNoContact);
        if (held != null && !held.isRemoved()) subs.add(held);
        java.util.Set<String> want = new java.util.HashSet<>();
        for (int i = 0; i < subs.size(); i++) {
            for (int j = i + 1; j < subs.size(); j++) {
                String key = subs.get(i).getUniqueId() + "|" + subs.get(j).getUniqueId();
                want.add(key);
                var h = noContact.get(key);
                if (h == null || !h.isValid()) {
                    h = SablePhysics.noContact(level, subs.get(i), subs.get(j));
                    if (h != null) noContact.put(key, h); else noContact.remove(key);
                }
            }
        }
        noContact.entrySet().removeIf(en -> {
            if (want.contains(en.getKey())) return false;
            try { if (en.getValue().isValid()) en.getValue().remove(); } catch (RuntimeException ignored) {}
            return true;
        });
    }

    /** Dormindo ou desmontando: as partes voltam a se encostar (viram um monte de blocos de verdade). */
    private void releaseNoContact() {
        for (var h : noContact.values()) {
            try { if (h.isValid()) h.remove(); } catch (RuntimeException ignored) {}
        }
        noContact.clear();
    }

    /**
     * Travado tentando andar: o corpo se desfaz em blocos que voam (só efeito, sem física) até {@code newRoot}
     * e o golem se remonta lá. Os blocos são os mesmos, nada se perde.
     */
    public void reformAt(ServerLevel level, Vector3d newRoot) {
        if (state != State.ACTIVE) return;
        releaseNoContact();
        int n = 0;
        for (PartState ps : parts.values()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub == null) continue;
            returnPlayerBlocks(level, ps, sub);
            for (Map.Entry<BlockPos, BlockState> e : ps.filled.entrySet()) {
                BlockState bs = SablePhysics.getBlock(sub, e.getKey().subtract(ps.geo.anchor));
                if (bs.isAir()) continue;
                FlyingBlock fb = new FlyingBlock();
                fb.state = bs;
                fb.part = ps.part;
                fb.voxel = e.getKey();
                fb.origin = SablePhysics.worldPoint(sub, e.getKey().subtract(ps.geo.anchor));
                fb.pos = new Vector3d(fb.origin);
                fb.age = 10; // já sai voando direto para o lugar
                // só uma parte dos blocos ganha um Block Display (o resto é rastro de partícula): bem mais leve
                if (n++ % 2 == 0) fb.display = spawnFlyDisplay(level, fb.pos, fb.state);
                flying.add(fb);
                ps.assigned.add(fb.voxel);
            }
            SablePhysics.remove(sub);
            ps.subLevel = null;
            ps.filled.clear();
            ps.chunks.clear();
        }
        root.set(newRoot);
        state = State.ASSEMBLING;
        reformed = true;
        wakeTicks = 0;
        level.playSound(null, newRoot.x, newRoot.y, newRoot.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.5f, 1.0f);
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] travado: desmontando e remontando à frente ({} blocos)", n);
    }

    /** O corpo pediu para levantar (caiu)? Só devolve true uma vez por pedido. */
    public boolean consumeStandUp() {
        boolean r = standUpRequested;
        standUpRequested = false;
        return r;
    }

    /** Acorda: levanta do monte onde o tronco estiver e remonta o que faltar. */
    public void wake(ServerLevel level) {
        if (state != State.SLEEPING) return;
        PartState torso = parts.get(Part.TORSO);
        ServerSubLevel sub = SablePhysics.get(level, torso.subLevel);
        if (sub != null) {
            Vector3d c = new Vector3d(SablePhysics.pose(sub).position());
            int ground = Ground.top(level, c.x, c.z, c.y);
            root.set(c.x, ground - shape.feetY(), c.z);
        }
        state = State.ASSEMBLING;
        wakeTicks = 0;
        rescanCooldown = 0;
        reformed = false;
        candidates.clear();
        level.playSound(null, root.x, root.y, root.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.5f, 0.8f);
    }

    /**
     * Ângulo de ombro (relativo ao tronco REAL, como os braços são controlados) para o braço apontar do ombro até
     * {@code target}. Sem tronco, devolve {@code fallback}.
     */
    public double shoulderAngleTo(ServerLevel level, boolean left, net.minecraft.world.phys.Vec3 target, double fallback) {
        PartState t = parts.get(Part.TORSO);
        ServerSubLevel sub = t.subLevel == null ? null : SablePhysics.get(level, t.subLevel);
        if (sub == null) return fallback;
        GolemPose.Xf a = worldActual(sub, shape.geo(Part.TORSO));
        Vector3d sh = a.apply(shape.point(left ? 5.5 : -5.5, 4, 0));
        Vector3d d = new Vector3d(target.x - sh.x, target.y - sh.y, target.z - sh.z);
        Vector3d local = new Quaterniond(a.q()).conjugate().transform(d);
        return Math.max(-1.6, Math.min(3.3, Math.atan2(local.z, -local.y)));
    }

    /** O topo da ombreira no mundo (onde dá para ficar em pé), se o tronco existir. */
    public @Nullable Vector3d shoulderTopWorld(ServerLevel level, boolean left) {
        PartState t = parts.get(Part.TORSO);
        ServerSubLevel sub = t.subLevel == null ? null : SablePhysics.get(level, t.subLevel);
        if (sub == null) return null;
        return worldActual(sub, shape.geo(Part.TORSO)).apply(shape.point(left ? 6 : -6, 5.5, 0));
    }

    /** Centro do punho (mão do antebraço) no mundo, se o antebraço existir. */
    public @Nullable Vector3d fistWorld(ServerLevel level, boolean left) {
        PartState ps = parts.get(left ? Part.FOREARM_LEFT : Part.FOREARM_RIGHT);
        ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
        if (sub == null) return null;
        return SablePhysics.worldPoint(sub, rel(ps, left ? 6 : -6, -6, 0));
    }

    /** Orientação do antebraço no mundo, se ele existir. */
    public @Nullable org.joml.Quaterniond forearmOrientation(ServerLevel level, boolean left) {
        PartState ps = parts.get(left ? Part.FOREARM_LEFT : Part.FOREARM_RIGHT);
        ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
        return sub == null ? null : new org.joml.Quaterniond(SablePhysics.pose(sub).orientation());
    }

    /** Cotovelo e punho do antebraço no mundo (o "taco" do golpe), se o antebraço existir. */
    public @Nullable Vector3d[] forearmWorld(ServerLevel level, boolean left) {
        PartState ps = parts.get(left ? Part.FOREARM_LEFT : Part.FOREARM_RIGHT);
        ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
        if (sub == null) return null;
        int x = left ? 6 : -6;
        return new Vector3d[]{
                SablePhysics.worldPoint(sub, rel(ps, x, -2, 0)),
                SablePhysics.worldPoint(sub, rel(ps, x, -7, 0))};
    }

    /** Centro da sola do pé (esquerdo ou direito) no mundo, se a canela existir. */
    public @Nullable Vector3d footWorld(ServerLevel level, boolean left) {
        PartState ps = parts.get(left ? Part.SHIN_LEFT : Part.SHIN_RIGHT);
        ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
        if (sub == null) return null;
        return SablePhysics.worldPoint(sub, rel(ps, left ? 2 : -2, -10, 0));
    }

    /** Um ponto do desenho grande (escala 1), neste tamanho, relativo ao âncora da parte. */
    private Vector3d rel(PartState ps, double x, double y, double z) {
        return shape.point(x, y, z).sub(ps.geo.anchor.getX(), ps.geo.anchor.getY(), ps.geo.anchor.getZ());
    }

    public double scale() { return shape.scale; }

    public GolemShape shape() { return shape; }

    /** A parte está inteira (para poder ser arremessada)? */
    public boolean isWhole(Part part) {
        PartState ps = parts.get(part);
        return ps.subLevel != null && ps.filled.size() == ps.geo.voxels.size();
    }

    /** Pedaço solto do corpo: o corpo físico e os blocos dele (posição relativa ao primeiro bloco). */
    public record Detached(UUID subLevel, Map<BlockPos, BlockState> blocks) {}

    /**
     * Solta uma parte do corpo (para arremessar): ela vira um corpo livre e o golem deixa de controlá-la.
     * Como ele se regenera enquanto está vivo, a parte volta a crescer com blocos novos.
     */
    public @Nullable Detached detachPart(Part part) {
        PartState ps = parts.get(part);
        if (ps.subLevel == null) return null;
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : ps.filled.entrySet()) blocks.put(e.getKey().subtract(ps.geo.anchor), e.getValue());
        Detached d = new Detached(ps.subLevel, blocks);
        ps.subLevel = null;
        ps.filled.clear();
        ps.assigned.clear();
        ps.chunks.clear();
        return d;
    }

    /** Uma junta no mundo e a parte que ela segura. */
    public record Joint(Part part, Vector3d at) {}

    // ---------------------------------------------------------------- luta contra outro golem

    private final EnumMap<Part, Double> jointWear = new EnumMap<>(Part.class);
    private int golemHitTicks;
    private double hardnessCache = -1;
    private long hardnessAt;

    /** Apanhou de outro golem: a regeneração fica bem mais lenta por um tempo (a luta tem que desgastar). */
    public void markGolemHit() { golemHitTicks = 240; }

    /** Dureza média dos blocos do corpo (pedra 1,5, ardósia 3, obsidiana 50): o material decide quanto aguenta. */
    public double hardness(ServerLevel level) {
        if (hardnessCache >= 0 && level.getGameTime() - hardnessAt < 100) return hardnessCache;
        double sum = 0; int n = 0;
        for (PartState ps : parts.values()) for (BlockState bs : ps.filled.values()) {
            float h = bs.getDestroySpeed(level, BlockPos.ZERO);
            if (h >= 0) { sum += h; n++; }
        }
        hardnessCache = n == 0 ? 1.5 : sum / n;
        hardnessAt = level.getGameTime();
        return hardnessCache;
    }

    /** Quanto o material resiste: 1 = pedra; obsidiana bem mais. Divide os blocos arrancados e multiplica o que a junta aguenta. */
    public double toughness(ServerLevel level) { return 1.0 + hardness(level) / 8.0; }

    /**
     * Um golpe perto de uma junta (ombro, cotovelo, quadril, joelho) desgasta ela; depois de alguns golpes (mais, se o
     * material for duro) o membro solta. Devolve a parte que deve cair, ou null.
     */
    public @Nullable Part wearJoint(ServerLevel level, net.minecraft.world.phys.Vec3 at, double tol, double amount) {
        Joint best = null;
        double bd = tol * tol;
        for (Joint j : joints(level)) {
            double d = j.at().distanceSquared(at.x, at.y, at.z);
            if (d < bd) { bd = d; best = j; }
        }
        if (best == null) return null;
        double w = jointWear.merge(best.part(), amount, Double::sum);
        double limit = 3.0 * toughness(level);
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] junta {} desgastada {}/{}", best.part(), String.format("%.1f", w), String.format("%.1f", limit));
        if (w < limit) return null;
        jointWear.remove(best.part());
        return best.part();
    }

    /** Onde estão as juntas agora (pescoço, ombros, cotovelos, quadris, joelhos), das partes que existem. */
    public List<Joint> joints(ServerLevel level) {
        List<Joint> out = new ArrayList<>();
        for (PartState ps : parts.values()) {
            Vector3d pv = GolemPose.pivot(ps.part);
            if (pv == null) continue;
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub == null) continue;
            out.add(new Joint(ps.part, SablePhysics.worldPoint(sub, rel(ps, pv.x, pv.y, pv.z))));
        }
        return out;
    }

    /**
     * Corta o membro na junta: a parte e o que está pendurado nela (ombro leva o antebraço, quadril leva a canela)
     * soltam do corpo inteiras, como corpos físicos, com um tranco {@code kick}. O golem regenera depois (devagar,
     * se a regeneração estiver travada).
     */
    public List<Detached> sever(ServerLevel level, Part part, Vector3d kick) {
        List<Part> chain = new ArrayList<>(List.of(part));
        switch (part) {
            case UPPER_ARM_LEFT -> chain.add(Part.FOREARM_LEFT);
            case UPPER_ARM_RIGHT -> chain.add(Part.FOREARM_RIGHT);
            case THIGH_LEFT -> chain.add(Part.SHIN_LEFT);
            case THIGH_RIGHT -> chain.add(Part.SHIN_RIGHT);
            default -> {}
        }
        List<Detached> out = new ArrayList<>();
        for (Part p : chain) {
            ServerSubLevel sub = SablePhysics.get(level, parts.get(p).subLevel);
            Detached d = detachPart(p);
            if (d == null) continue;
            if (sub != null) SablePhysics.push(level, sub, new Vector3d(kick), new Vector3d(kick.z * 0.2, 0.6, -kick.x * 0.2));
            out.add(d);
        }
        // o que estava voando para essas partes cai
        for (Iterator<FlyingBlock> it = flying.iterator(); it.hasNext(); ) {
            FlyingBlock fb = it.next();
            if (!chain.contains(fb.part)) continue;
            parts.get(fb.part).assigned.remove(fb.voxel);
            endFlying(level, fb, true);
            it.remove();
        }
        return out;
    }

    public int flyingCount() { return flying.size(); }

    public String debugParts() {
        StringBuilder sb = new StringBuilder();
        for (PartState ps : parts.values()) {
            sb.append(ps.part.name()).append('=').append(ps.filled.size()).append('/').append(ps.geo.voxels.size())
                    .append(ps.subLevel == null ? "(sem corpo) " : " ");
        }
        return sb.toString();
    }

    public int blockCount() {
        int n = 0;
        for (PartState ps : parts.values()) n += ps.filled.size();
        return n;
    }

    // ================================================================ tick

    public void tick(ServerLevel level) {
        if (graceTicks > 0) graceTicks--;
        if (heldTicks > 0) heldTicks--;
        if (golemHitTicks > 0) golemHitTicks--;
        if (liftedTicks > 0) liftedTicks--;
        if (suppressTicks > 0) {
            suppressTicks--;
            // a magia corroendo: fumaça roxa saindo do peito enquanto a regeneração está travada
            if (level.getGameTime() % 4 == 0 && state != State.COLLAPSING) {
                Vector3d c = coreWorld(level);
                level.sendParticles(ParticleTypes.WITCH, c.x, c.y, c.z, 4, 2.0, 3.0, 1.5, 0.02);
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 3, 2.0, 3.0, 1.5, 0.02);
            }
        }
        if (state == State.ACTIVE || reformed) {
            double rate = GolemConfig.REGEN_PER_SECOND.get() / 20.0;
            if (suppressTicks > 0) rate *= GolemConfig.REGEN_SUPPRESSED_FACTOR.get();
            if (golemHitTicks > 0) rate *= 0.2; // no meio da luta com outro golem, quase não se refaz
            regenBudget = Math.min(regenBudget + rate, 4.0);
        }
        switch (state) {
            case ASSEMBLING, ACTIVE -> {
                if (level.getGameTime() % 5 == 0) verifyParts(level);
                launchBlocks(level);
                updateFlying(level);
                controlParts(level);
                checkFallen(level);
                checkTangled(level);
                if (syncPending || level.getGameTime() % 10 == 0) syncNoContact(level);
                if (level.getGameTime() % 2 == 0) eyes(level);
                if (state == State.ASSEMBLING && flying.isEmpty() && (reformed || isComplete() || (candidates.isEmpty() && rescanCooldown > 0))) {
                    state = State.ACTIVE;
                    grownOnce = true;
                    reformed = false;
                }
            }
            case SLEEPING -> {
                if (level.getGameTime() % 20 == 0) verifyParts(level);
            }
            case COLLAPSING -> {
                if (level.getGameTime() % 5 == 0) verifyParts(level);
                if (--collapseTimer <= 0) dissolve(level);
            }
        }
    }

    private boolean grownOnce;

    /** Já ficou de pé completo alguma vez (o relógio do golem da natureza só corre depois disso). */
    public boolean hasGrownOnce() { return grownOnce || state == State.ACTIVE; }

    /** Quanto do corpo já está montado (0 a 1). */
    public double assemblyProgress() {
        int have = 0, total = 0;
        for (PartState ps : parts.values()) { have += ps.filled.size(); total += ps.geo.voxels.size(); }
        return total == 0 ? 0 : have / (double) total;
    }

    public boolean isComplete() {
        for (PartState ps : parts.values()) if (ps.filled.size() < ps.geo.voxels.size()) return false;
        return true;
    }

    /** Solta o corpo: os músculos param e tudo cai com a física. Depois de um tempo, os blocos voltam ao mundo. */
    public void collapse() {
        if (state == State.COLLAPSING) return;
        state = State.COLLAPSING;
        releaseNoContact();
        collapseTimer = GolemConfig.COLLAPSE_TICKS.get();
    }

    public boolean isDissolved() {
        return state == State.COLLAPSING && collapseTimer <= 0;
    }

    // ================================================================ montagem

    private void launchBlocks(ServerLevel level) {
        int max = GolemConfig.MAX_FLYING_BLOCKS.get();
        int launched = 0;
        // montado (ACTIVE): só repõe o que a regeneração deixa (por segundo); montando, vai no máximo
        boolean regen = state == State.ACTIVE || reformed;
        while (flying.size() < max && launched < (regen ? 4 : 3) && (!regen || regenBudget >= 1.0)) {
            // manda o próximo bloco para a parte que mais falta preencher
            PartState target = null;
            BlockPos voxel = null;
            int bestMissing = 0;
            if (kind.grows()) {
                // brota de baixo para cima: a próxima parte só começa quando a de baixo já cresceu boa parte
                int bestRank = Integer.MAX_VALUE;
                for (PartState ps : parts.values()) {
                    int rank = GolemKind.growRank(ps.part);
                    if (rank > bestRank || !canStartGrowing(ps.part)) continue;
                    BlockPos v = nextVoxel(ps);
                    if (v != null && (rank < bestRank || ps.filled.size() < target.filled.size())) {
                        target = ps; voxel = v; bestRank = rank;
                    }
                }
                if (voxel == null) return;
                if (!sprout(level, target, voxel)) return;
                launched++;
                if (regen) regenBudget -= 1.0;
                continue;
            }
            // vai para a parte MENOS completa em proporção (não a que falta mais bloco): assim os membros crescem
            // juntos e, se os blocos acabarem, o golem fica magro por igual, nunca com um braço cheio e o outro vazio
            double bestFill = Double.MAX_VALUE;
            for (PartState ps : parts.values()) {
                int total = ps.geo.voxels.size();
                if (total == 0) continue;
                double fill = (ps.filled.size() + ps.assigned.size()) / (double) total;
                if (fill >= 1.0 || fill >= bestFill) continue;
                BlockPos v = nextVoxel(ps);
                if (v != null) { target = ps; voxel = v; bestFill = fill; }
            }
            if (voxel == null) return;

            BlockPos from = nextCandidate(level);
            if (from == null) return;

            BlockState bs = level.getBlockState(from);
            try {
                level.levelEvent(2001, from, Block.getId(bs));
                level.setBlock(from, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            } catch (RuntimeException e) {
                dev.aetherfall.golems.AetherGolems.LOGGER.error("Falha ao arrancar bloco para o golem em {}", from, e);
                return;
            }
            // o bloco voa como efeito visual (sem física): bem mais leve, e magias de puxar/empurrar não mexem nele
            FlyingBlock fb = new FlyingBlock();
            fb.subLevel = null;
            fb.state = kind.refine(bs);
            fb.part = target.part;
            fb.voxel = voxel;
            fb.origin = new Vector3d(from.getX() + 0.5, from.getY() + 0.5, from.getZ() + 0.5);
            fb.pos = new Vector3d(fb.origin);
            fb.display = spawnFlyDisplay(level, fb.pos, fb.state);
            flying.add(fb);
            target.assigned.add(voxel);
            launched++;
            if (regen) regenBudget -= 1.0;
        }
    }

    /** Golem da natureza: as partes de cima só começam quando as de baixo estão crescidas. */
    private boolean canStartGrowing(Part p) {
        int rank = GolemKind.growRank(p);
        for (PartState o : parts.values()) {
            if (GolemKind.growRank(o.part) < rank && o.integrity() < 0.7) return false;
        }
        return true;
    }

    /**
     * Golem da natureza: o bloco de madeira cresce direto no lugar dele (como um galho crescendo), de baixo para cima.
     * Um rastro de partículas sobe do chão até ali, e a terra embaixo se abre.
     */
    private boolean sprout(ServerLevel level, PartState target, BlockPos voxel) {
        Vector3d slot = slotWorld(level, target, voxel);
        BlockState bs = GolemKind.growMaterial(wood, target.part, target.geo.unit(voxel), level.random);
        if (target.subLevel == null) {
            UUID body = null;
            try {
                body = SablePhysics.spawnBlockBody(level, BlockPos.containing(slot.x, slot.y, slot.z), bs);
            } catch (RuntimeException e) {
                dev.aetherfall.golems.AetherGolems.LOGGER.error("Falha ao brotar o golem em {}", slot, e);
            }
            if (body == null) return false;
            target.subLevel = body;
            target.chunks.clear();
            target.filled.put(voxel, bs);
        } else {
            ServerSubLevel partSub = SablePhysics.get(level, target.subLevel);
            if (partSub == null) return false;
            SablePhysics.setBlock(partSub, voxel.subtract(target.geo.anchor), bs, target.chunks);
            target.filled.put(voxel, bs);
            grow(level, target, partSub, voxel, bs);
        }
        // a seiva sobe do chão até o bloco
        int gy = Ground.top(level, slot.x, slot.z, slot.y);
        if (level.random.nextInt(3) == 0) {
            for (double y = gy; y < slot.y; y += 1.5) {
                level.sendParticles(ParticleTypes.COMPOSTER, slot.x, y, slot.z, 1, 0.3, 0.2, 0.3, 0);
            }
            BlockPos g = BlockPos.containing(slot.x, gy - 1, slot.z);
            BlockState ground = level.getBlockState(g);
            if (!ground.isAir()) level.levelEvent(2001, g, Block.getId(ground));
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, slot.x, slot.y, slot.z, 2, 0.4, 0.4, 0.4, 0);
        if (level.random.nextInt(5) == 0) {
            level.playSound(null, slot.x, slot.y, slot.z, bs.getSoundType().getPlaceSound(), SoundSource.HOSTILE, 1.0f, 0.6f + level.random.nextFloat() * 0.3f);
        }
        if (level.random.nextInt(9) == 0) {
            level.playSound(null, slot.x, gy, slot.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 1.2f, 0.6f);
        }
        return true;
    }

    private @Nullable BlockPos nextVoxel(PartState ps) {
        if (ps.subLevel == null) {
            GolemShape.Geo p = ps.geo;
            return ps.assigned.contains(p.anchor) ? null : p.anchor;
        }
        for (BlockPos v : ps.geo.growthOrder) {
            if (ps.filled.containsKey(v) || ps.assigned.contains(v)) continue;
            // só posições que já encostam no corpo: o bloco encaixa assim que chega, sem ficar esperando no ar
            if (ps.touchesFilled(v)) return v;
        }
        return null;
    }

    private @Nullable BlockPos nextCandidate(ServerLevel level) {
        if (candidates.isEmpty()) {
            if (rescanCooldown-- > 0) return null;
            rescan(level);
            rescanCooldown = 40;
        }
        while (!candidates.isEmpty()) {
            BlockPos p = candidates.poll();
            if (canPull(level, p)) return p;
        }
        return null;
    }

    /** Procura blocos do terreno em volta, do mais perto para o mais longe, sem escolher material. */
    private void rescan(ServerLevel level) {
        candidates.clear();
        int r = GolemConfig.PULL_RADIUS.get();
        BlockPos ground = groundCenter();
        List<BlockPos> found = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // qualquer altura perto (um pouco abaixo e bem acima): entulho de golem morto, blocos soltos no ar
        for (int dy = -6; dy <= 12; dy++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dz * dz > r * r) continue;
                    m.set(ground.getX() + dx, ground.getY() + dy, ground.getZ() + dz);
                    if (canPull(level, m)) found.add(m.immutable());
                }
        Random rnd = new Random(level.getGameTime());
        Map<BlockPos, Double> dist = new HashMap<>();
        int surface = surfaceLevel(level, ground, r);
        for (BlockPos p : found) {
            double d = Math.sqrt(p.distSqr(ground)) + rnd.nextDouble() * 0.7;
            // acima do chão normal (entulho, monte, bloco flutuando) vem primeiro: o golem limpa a bagunça antes de cavar
            if (p.getY() >= surface) d -= 8;
            dist.put(p, d);
        }
        found.sort(Comparator.comparingDouble(dist::get));
        candidates.addAll(found);
    }

    private BlockPos groundCenter() {
        return BlockPos.containing(root.x, root.y + shape.feetY() - 0.5, root.z);
    }

    private boolean canPull(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p) || SablePhysics.isInPlotGrid(level, p)) return false;
        BlockState s = level.getBlockState(p);
        if (s.isAir() || !s.getFluidState().isEmpty() || !s.isSolid() || s.hasBlockEntity()) return false;
        float hardness = s.getDestroySpeed(level, p);
        if (hardness < 0 || hardness > GolemConfig.BLOCK_MAX_HARDNESS.get()) return false;
        if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || s.hasProperty(BlockStateProperties.BED_PART)) return false;
        if (isUnderFeet(p)) return false;
        boolean exposed = false;
        for (Direction d : Direction.values()) {
            if (!level.getBlockState(p.relative(d)).isSolid()) { exposed = true; break; }
        }
        return exposed;
    }

    /** O chão embaixo dos pés (e uma margem) nunca é arrancado, senão ele afunda. */
    boolean isUnderFeet(BlockPos p) {
        int margin = GolemConfig.FOOT_PROTECTION.get();
        double groundY = root.y + shape.feetY();
        if (p.getY() >= groundY) return false;
        Quaterniond q = GolemMath.yaw(yaw);
        for (BlockPos f : shape.footprint()) {
            Vector3d w = q.transform(new Vector3d(f.getX(), 0, f.getZ())).add(root);
            double dx = Math.abs(p.getX() + 0.5 - w.x), dz = Math.abs(p.getZ() + 0.5 - w.z);
            if (dx <= margin + 0.5 && dz <= margin + 0.5) return true;
        }
        return false;
    }

    /** Bloco voando como efeito: um Block Display do próprio jogo, sem física (leve para o servidor). */
    private static @Nullable UUID spawnFlyDisplay(ServerLevel level, Vector3d c, BlockState st) {
        net.minecraft.world.entity.Display.BlockDisplay d = net.minecraft.world.entity.EntityType.BLOCK_DISPLAY.create(level);
        if (d == null) return null;
        CompoundTag t = d.saveWithoutId(new CompoundTag());
        t.put("block_state", NbtUtils.writeBlockState(st));
        t.putInt("teleport_duration", 2);
        d.load(t);
        d.addTag("aethergolems_shatter"); // some sozinho se o mundo for salvo e carregado no meio do voo
        d.moveTo(c.x - 0.5, c.y - 0.5, c.z - 0.5);
        level.addFreshEntity(d);
        return d.getUUID();
    }

    private static void discardDisplay(ServerLevel level, @Nullable UUID id) {
        if (id == null) return;
        net.minecraft.world.entity.Entity e = level.getEntity(id);
        if (e != null) e.discard();
    }

    /** Tira o bloco do voo; se {@code drop}, ele volta ao mundo onde está. */
    private void endFlying(ServerLevel level, FlyingBlock fb, boolean drop) {
        Vector3d at = fb.pos;
        if (fb.subLevel != null) {
            ServerSubLevel sub = SablePhysics.get(level, fb.subLevel);
            if (sub != null) {
                at = new Vector3d(SablePhysics.pose(sub).position());
                SablePhysics.remove(sub);
            } else at = null;
        }
        discardDisplay(level, fb.display);
        if (drop && at != null && !kind.vanishes()) returnToWorld(level, at, fb.state);
    }

    private void updateFlying(ServerLevel level) {
        double maxSpeed = GolemConfig.FLY_SPEED.get() * 0.5; // blocos voam na metade da velocidade configurada
        Iterator<FlyingBlock> it = flying.iterator();
        while (it.hasNext()) {
            FlyingBlock fb = it.next();
            PartState ps = parts.get(fb.part);
            if (fb.subLevel == null) { // bloco visual: anda em linha reta, atravessa tudo
                fb.age++;
                if (fb.pos == null) fb.pos = new Vector3d(fb.origin);
                if (fb.display != null && level.getEntity(fb.display) == null) fb.display = spawnFlyDisplay(level, fb.pos, fb.state);
                Vector3d target = fb.age < 10 ? new Vector3d(fb.origin).add(0, 2.5, 0) : slotWorld(level, ps, fb.voxel);
                Vector3d to = new Vector3d(target).sub(fb.pos);
                double dist = to.length();
                boolean canMerge = ps.subLevel == null ? fb.voxel.equals(parts.get(fb.part).geo.anchor) : ps.touchesFilled(fb.voxel);
                if (fb.age >= 10 && canMerge && (dist < 1.1 || fb.age > 400)) {
                    discardDisplay(level, fb.display);
                    mergeVisual(level, ps, fb, target);
                    it.remove();
                    continue;
                }
                double step = Math.min(dist, Math.max(0.25, Math.min(maxSpeed / 20.0, dist * 0.25)));
                if (dist > 1e-6) fb.pos.add(to.mul(step / dist));
                net.minecraft.world.entity.Entity d = fb.display == null ? null : level.getEntity(fb.display);
                if (d != null) d.moveTo(fb.pos.x - 0.5, fb.pos.y - 0.5, fb.pos.z - 0.5);
                if (fb.age % 3 == 0) level.sendParticles(ParticleTypes.ENCHANT, fb.pos.x, fb.pos.y, fb.pos.z, 1, 0.3, 0.3, 0.3, 0.2);
                continue;
            }
            ServerSubLevel sub = SablePhysics.get(level, fb.subLevel);
            if (sub == null) { // destruído ou descarregado no caminho
                if (graceTicks > 0) continue;
                ps.assigned.remove(fb.voxel);
                it.remove();
                continue;
            }
            fb.age++;
            Vector3d pos = new Vector3d(SablePhysics.pose(sub).position());
            Vector3d target = fb.age < 10 ? new Vector3d(fb.origin).add(0, 2.5, 0) : slotWorld(level, ps, fb.voxel);
            Vector3d toTarget = new Vector3d(target).sub(pos);
            double dist = toTarget.length();

            boolean canMerge = ps.subLevel == null ? fb.voxel.equals(parts.get(fb.part).geo.anchor) : ps.touchesFilled(fb.voxel);
            if (fb.age >= 10 && canMerge && (dist < 1.1 || fb.age > 400)) {
                merge(level, ps, fb, sub);
                it.remove();
                continue;
            }

            Vector3d vDes = dist > 1e-6 ? new Vector3d(toTarget).mul(Math.min(maxSpeed, dist * 3.0) / dist) : new Vector3d();
            Vector3d dv = GolemMath.clampLength(vDes.sub(SablePhysics.linearVelocity(sub)), 6.0);
            Vector3d dw = SablePhysics.angularVelocity(sub).mul(dist < 4 ? -0.3 : -0.05);
            SablePhysics.push(level, sub, dv, dw);

            if (fb.age % 2 == 0) {
                level.sendParticles(ParticleTypes.ENCHANT, pos.x, pos.y, pos.z, 2, 0.3, 0.3, 0.3, 0.2);
            }
        }
    }

    /** Bloco visual chegou: vira bloco de verdade da parte (o primeiro bloco cria o corpo físico da parte). */
    private void mergeVisual(ServerLevel level, PartState ps, FlyingBlock fb, Vector3d at) {
        ps.assigned.remove(fb.voxel);
        if (ps.subLevel == null) {
            UUID body = SablePhysics.spawnBlockBody(level, BlockPos.containing(at.x, at.y, at.z), fb.state);
            if (body == null) { if (!kind.vanishes()) returnToWorld(level, at, fb.state); return; }
            ps.subLevel = body;
            ps.chunks.clear();
            ps.filled.put(fb.voxel, fb.state);
        } else {
            ServerSubLevel partSub = SablePhysics.get(level, ps.subLevel);
            if (partSub == null) { if (!kind.vanishes()) returnToWorld(level, at, fb.state); return; }
            fb.state = kind.finish(fb.state, ps.part, ps.geo.unit(fb.voxel));
            SablePhysics.setBlock(partSub, fb.voxel.subtract(ps.geo.anchor), fb.state, ps.chunks);
            ps.filled.put(fb.voxel, fb.state);
            grow(level, ps, partSub, fb.voxel, fb.state);
        }
        Vector3d p = slotWorld(level, ps, fb.voxel);
        level.playSound(null, p.x, p.y, p.z, fb.state.getSoundType().getPlaceSound(), SoundSource.HOSTILE, 1.0f, 0.8f);
        level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 4, 0.3, 0.3, 0.3, 0.02);
    }

    private void merge(ServerLevel level, PartState ps, FlyingBlock fb, ServerSubLevel flyingSub) {
        ps.assigned.remove(fb.voxel);
        if (ps.subLevel != null) fb.state = kind.finish(fb.state, ps.part, ps.geo.unit(fb.voxel));
        if (ps.subLevel == null) {
            // o primeiro bloco da parte vira o próprio corpo físico dela
            ps.subLevel = fb.subLevel;
            ps.chunks.clear();
            ps.filled.put(fb.voxel, fb.state);
        } else {
            ServerSubLevel partSub = SablePhysics.get(level, ps.subLevel);
            if (partSub == null) return;
            SablePhysics.setBlock(partSub, fb.voxel.subtract(ps.geo.anchor), fb.state, ps.chunks);
            SablePhysics.remove(flyingSub);
            ps.filled.put(fb.voxel, fb.state);
            grow(level, ps, partSub, fb.voxel, fb.state);
        }
        Vector3d p = slotWorld(level, ps, fb.voxel);
        level.playSound(null, p.x, p.y, p.z, fb.state.getSoundType().getPlaceSound(), SoundSource.HOSTILE, 1.0f, 0.8f);
        level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 4, 0.3, 0.3, 0.3, 0.02);
    }

    /** Golem da natureza: quando um bloco do topo encaixa, algo nasce em cima dele (planta, musgo, copa). */
    private void grow(ServerLevel level, PartState ps, ServerSubLevel sub, BlockPos voxel, BlockState placed) {
        BlockPos up = voxel.above();
        for (PartState o : parts.values()) if (o.geo.contains(up)) return; // em cima é outra parte (ou esta)
        BlockState g = kind.growth(ps.part, ps.geo.unit(voxel), placed, wood, level.random);
        if (g == null) return;
        BlockPos off = up.subtract(ps.geo.anchor);
        if (!SablePhysics.getBlock(sub, off).isAir()) return;
        SablePhysics.setBlock(sub, off, g, ps.chunks);
    }

    // ================================================================ estado das partes

    /** Confere quais blocos ainda existem em cada parte (fogo, explosões, jogadores quebrando…). */
    private void verifyParts(ServerLevel level) {
        for (PartState ps : parts.values()) {
            if (ps.subLevel == null) continue;
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub == null) {
                if (graceTicks > 0) continue;
                ps.subLevel = null;
                ps.filled.clear();
                ps.chunks.clear();
                continue;
            }
            ps.filled.entrySet().removeIf(e -> {
                BlockState now = SablePhysics.getBlock(sub, e.getKey().subtract(ps.geo.anchor));
                if (!now.isAir()) {
                    e.setValue(now); // pode ter mudado (grama coberta vira terra, cobre oxida…): continua lá
                    return false;
                }
                return true; // quebrou, queimou, explodiu
            });
            if (ps.filled.isEmpty()) {
                SablePhysics.remove(sub);
                ps.subLevel = null;
                ps.chunks.clear();
            }
        }
    }

    // ================================================================ músculos

    private void controlParts(ServerLevel level) {
        Quaterniond body = GolemMath.yaw(yaw);
        boolean leftOk = legHolds(Part.THIGH_LEFT, Part.SHIN_LEFT);
        boolean rightOk = legHolds(Part.THIGH_RIGHT, Part.SHIN_RIGHT);
        boolean assembling = state == State.ASSEMBLING;

        if (limpTicks > 0) { limpTicks--; return; } // teste: músculos desligados
        partErr.clear();
        partIdeal.clear();
        Vector3d bodyRoot = new Vector3d(root);
        Quaterniond bodyRot = new Quaterniond(body);
        var solved = pose.solve(shape.scale);
        // ao acordar, a força volta aos poucos (levanta do monte sem arremessar nada)
        if (wakeTicks < 1000) wakeTicks++;
        double strength = Math.min(1.0, 0.25 + wakeTicks / 80.0);
        if (!assembling && !leftOk && !rightOk) {
            // sem as duas pernas: o tronco desce até o chão e continua vivo — rasteja e luta com os braços
            bodyRoot.add(0, -CRAWL_DROP * shape.scale, 0);
        } else if (!assembling && leftOk != rightOk) {
            // uma perna só: ajoelha no toco da perna quebrada, tombado para esse lado
            double side = leftOk ? -1 : 1; // +X = esquerda do golem
            bodyRot.rotateZ(Math.toRadians(-20 * side));
            bodyRoot.add(0, -3.2 * shape.scale, 0);
        }

        for (PartState ps : parts.values()) {
            if (ps.subLevel == null) continue;
            // a parte presa pela levitação é da magia: o músculo dela não briga com o feitiço
            if (heldTicks > 0 && ps.subLevel.equals(heldSub)) continue;
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub == null) continue;
            // a perna quebrada perde o controle (as duas partes dela)
            if (!assembling && ((ps.part.isLeftLeg() && !leftOk) || (ps.part.isRightLeg() && !rightOk))) continue;

            Pose3dc pose = SablePhysics.pose(sub);
            Vector3d anchorPlot = SablePhysics.plotPoint(sub, BlockPos.ZERO);
            GolemPose.Xf xf = solved.get(ps.part);
            GolemPose.Xf target = worldIdeal(bodyRot, bodyRoot, xf);
            // braços presos de verdade: o braço segue o tronco REAL e o antebraço segue o braço REAL
            // (se o de cima atrasa num golpe rápido, o de baixo não "passa na frente" e o cotovelo nunca dobra ao contrário)
            Part parent = armParent(ps.part);
            if (!assembling && parent != null) {
                PartState pp = parts.get(parent);
                ServerSubLevel psub = pp.subLevel == null ? null : SablePhysics.get(level, pp.subLevel);
                if (psub != null) {
                    GolemPose.Xf parentIdeal = worldIdeal(bodyRot, bodyRoot, solved.get(parent));
                    GolemPose.Xf parentReal = worldActual(psub, shape.geo(parent));
                    double drift = parentReal.apply(parent.local(parent.anchor)).distance(parentIdeal.apply(parent.local(parent.anchor)));
                    if (drift < 6.0) target = chain(parentReal, parentIdeal, target);
                }
            }
            Quaterniond partRot = new Quaterniond(target.q());
            Vector3d anchorTarget = target.apply(ps.geo.local(ps.geo.anchor));
            {   // diagnóstico: quanto a parte está longe de onde deveria (graus e blocos)
                Vector3d errV = GolemMath.toRotationVector(new Quaterniond(partRot).mul(new Quaterniond(pose.orientation()).conjugate()));
                Vector3d anchorNow = pose.transformPosition(new Vector3d(anchorPlot), new Vector3d());
                lastError.put(ps.part, String.format("%s=%.0f°/%.1f", ps.part.name().replace("_LEFT", "L").replace("_RIGHT", "R"),
                        Math.toDegrees(errV.length()), anchorNow.distance(anchorTarget)));
            }
            Vector3d comTarget = partRot.transform(new Vector3d(pose.rotationPoint()).sub(anchorPlot)).add(anchorTarget);
            {   // para desenroscar: quanto esta parte está fora do lugar e onde ela deveria estar
                Vector3d errV = GolemMath.toRotationVector(new Quaterniond(partRot).mul(new Quaterniond(pose.orientation()).conjugate()));
                double dist = pose.transformPosition(new Vector3d(anchorPlot), new Vector3d()).distance(anchorTarget);
                partErr.put(ps.part, new double[]{dist, Math.toDegrees(errV.length())});
                partIdeal.put(ps.part, new GolemPose.Xf(new Quaterniond(partRot), new Vector3d(comTarget)));
            }

            if (!assembling && (ps.part == Part.FOREARM_LEFT || ps.part == Part.FOREARM_RIGHT)) {
                Vector3d errF = GolemMath.toRotationVector(new Quaterniond(partRot).mul(new Quaterniond(pose.orientation()).conjugate()));
                double distF = pose.transformPosition(new Vector3d(anchorPlot), new Vector3d()).distance(anchorTarget);
                if (Math.toDegrees(errF.length()) > 45 || distF > 1.0) {
                    // a mão não acompanhou o braço (deu a volta nele): encaixa de volta no cotovelo
                    SablePhysics.teleport(level, sub, comTarget, partRot);
                    pose = SablePhysics.pose(sub);
                }
            }
            double a = agility * strength * (parent != null ? 1.35 : 1.0); // braços: um pouco mais ágeis para acompanhar o tronco
            Vector3d vDes = GolemMath.clampLength(comTarget.sub(pose.position()).mul(4.0 * Math.min(a, 2.0)), GolemConfig.PART_SPEED.get() * a);
            Vector3d err = GolemMath.toRotationVector(new Quaterniond(partRot).mul(new Quaterniond(pose.orientation()).conjugate()));
            Vector3d wDes = GolemMath.clampLength(err.mul(4.0 * Math.min(a, 2.0)), GolemConfig.PART_TURN.get() * a);
            if (ps.part == Part.TORSO) {
                torsoDrift = pose.transformPosition(new Vector3d(anchorPlot), new Vector3d()).distance(anchorTarget);
                torsoTilt = Math.toDegrees(err.length());
            }
            // a diferença para a velocidade de verdade é feita no tick de física (SablePhysics.drive)
            SablePhysics.drive(level, sub, vDes, GolemConfig.PART_ACCEL.get() * a, wDes, GolemConfig.PART_ACCEL.get() * 0.6 * a);
        }
    }

    private final java.util.EnumMap<Part, String> lastError = new java.util.EnumMap<>(Part.class);

    /** Quanto o tronco desce sem as pernas (fica com a cintura quase no chão). */
    public static final double CRAWL_DROP = 6.5;

    /** Diagnóstico: erro de cada parte em relação à pose pedida (para o teste automático). */
    public String debugErrors() { return String.join(" ", lastError.values()); }

    private static @Nullable Part armParent(Part p) {
        return switch (p) {
            case UPPER_ARM_LEFT, UPPER_ARM_RIGHT -> Part.TORSO;
            case FOREARM_LEFT -> Part.UPPER_ARM_LEFT;
            case FOREARM_RIGHT -> Part.UPPER_ARM_RIGHT;
            default -> null;
        };
    }

    /** Transformação ideal da parte no mundo (corpo-local → mundo). */
    private static GolemPose.Xf worldIdeal(Quaterniond bodyRot, Vector3d bodyRoot, GolemPose.Xf xf) {
        return new GolemPose.Xf(new Quaterniond(bodyRot).mul(xf.q()), bodyRot.transform(new Vector3d(xf.t())).add(bodyRoot));
    }

    /** Onde a parte está de verdade (corpo-local → mundo), pela pose física dela. */
    private static GolemPose.Xf worldActual(ServerSubLevel sub, GolemShape.Geo part) {
        Pose3dc pose = SablePhysics.pose(sub);
        Quaterniond q = new Quaterniond(pose.orientation());
        Vector3d anchorWorld = pose.transformPosition(SablePhysics.plotPoint(sub, BlockPos.ZERO), new Vector3d());
        Vector3d t = anchorWorld.sub(q.transform(part.local(part.anchor)));
        return new GolemPose.Xf(q, t);
    }

    /** Alvo do filho preso ao pai real: pai_real ∘ pai_ideal⁻¹ ∘ filho_ideal. */
    private static GolemPose.Xf chain(GolemPose.Xf parentReal, GolemPose.Xf parentIdeal, GolemPose.Xf childIdeal) {
        Quaterniond inv = new Quaterniond(parentIdeal.q()).conjugate();
        Quaterniond relQ = new Quaterniond(inv).mul(childIdeal.q());
        Vector3d relT = inv.transform(new Vector3d(childIdeal.t()).sub(parentIdeal.t()));
        Quaterniond q = new Quaterniond(parentReal.q()).mul(relQ);
        Vector3d t = parentReal.q().transform(new Vector3d(relT)).add(parentReal.t());
        return new GolemPose.Xf(q, t);
    }

    /** Uma perna sustenta enquanto a coxa e a canela têm pelo menos metade dos blocos e o pé ainda existe. */
    private boolean legHolds(Part thigh, Part shin) {
        PartState t = parts.get(thigh), sh = parts.get(shin);
        if (t.subLevel == null || sh.subLevel == null) return false;
        if (t.integrity() < 0.5 || sh.integrity() < 0.5) return false;
        // a sola desta canela (cada canela tem a sua: no golem pequeno as duas podem não ficar na mesma altura)
        int sole = Integer.MAX_VALUE;
        for (BlockPos v : sh.geo.voxels) sole = Math.min(sole, v.getY());
        int need = 0, foot = 0;
        for (BlockPos v : sh.geo.voxels) if (v.getY() == sole) need++;
        for (BlockPos v : sh.filled.keySet()) if (v.getY() == sole) foot++;
        return foot >= Math.min(3, Math.max(1, need - 1));
    }

    /** Dois pontos de luz dourada na frente da cabeça. */
    private void eyes(ServerLevel level) {
        PartState head = parts.get(Part.HEAD);
        ServerSubLevel sub = SablePhysics.get(level, head.subLevel);
        if (sub == null) return;
        Vector3d forward = new Quaterniond(SablePhysics.pose(sub).orientation()).transform(new Vector3d(0, 0, 0.56 * Math.max(0.6, shape.scale)));
        var dust = new net.minecraft.core.particles.DustParticleOptions(kind.eyeColor, (float) (2.4 * Math.max(0.5, shape.scale)));
        for (BlockPos eye : new BlockPos[]{shape.eye(true), shape.eye(false)}) {
            if (!head.filled.containsKey(eye)) continue; // olho arrancado
            Vector3d p = SablePhysics.worldPoint(sub, eye.subtract(head.geo.anchor)).add(forward);
            level.sendParticles(dust, p.x, p.y, p.z, 2, 0.03, 0.03, 0.03, 0);
            level.sendParticles(ParticleTypes.GLOW, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0);
        }
    }

    /** Onde está agora (no mundo) o centro do voxel {@code voxel} da parte: no corpo real se ele existir, senão na pose desejada. */
    private Vector3d slotWorld(ServerLevel level, PartState ps, BlockPos voxel) {
        ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
        if (sub != null) return SablePhysics.worldPoint(sub, voxel.subtract(ps.geo.anchor));
        Quaterniond q = GolemMath.yaw(yaw);
        return q.transform(pose.solve(shape.scale).get(ps.part).apply(ps.geo.local(voxel))).add(root);
    }

    /** Centro do núcleo no mundo: dentro do tronco se ele já existir. */
    public Vector3d coreWorld(ServerLevel level) {
        PartState torso = parts.get(Part.TORSO);
        ServerSubLevel sub = SablePhysics.get(level, torso.subLevel);
        if (sub != null) return SablePhysics.worldPoint(sub, BlockPos.ZERO.subtract(parts.get(Part.TORSO).geo.anchor));
        return new Vector3d(root);
    }

    // ================================================================ fim

    /** Os blocos voltam a ser blocos do mundo onde caíram (ou viram item se não houver espaço). */
    private void dissolve(ServerLevel level) {
        List<BlockState> pile = new ArrayList<>();
        for (PartState ps : parts.values()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub != null) {
                int n = 0;
                for (Map.Entry<BlockPos, BlockState> e : ps.filled.entrySet()) {
                    BlockPos off = e.getKey().subtract(ps.geo.anchor);
                    BlockState bs = SablePhysics.getBlock(sub, off);
                    if (bs.isAir()) continue;
                    Vector3d w = SablePhysics.worldPoint(sub, off);
                    if (kind.vanishes()) {
                        // a magia acaba: a madeira vira folhas que se espalham, não sobra bloco nenhum
                        if (n++ % 3 == 0) level.sendParticles(ParticleTypes.CHERRY_LEAVES, w.x, w.y, w.z, 3, 0.4, 0.4, 0.4, 0.02);
                    } else {
                        pile.add(bs); // vai para o terreno arrumado, não onde caiu
                    }
                }
                returnPlayerBlocks(level, ps, sub);
                SablePhysics.remove(sub);
            }
            ps.subLevel = null;
            ps.filled.clear();
            ps.assigned.clear();
        }
        for (FlyingBlock fb : flying) endFlying(level, fb, true);
        flying.clear();
        if (!pile.isEmpty()) tidyReturn(level, pile);
        level.playSound(null, root.x, root.y, root.z, kind.vanishes() ? SoundEvents.AZALEA_LEAVES_BREAK : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR,
                SoundSource.HOSTILE, 1.5f, 0.6f);
    }

    /** Folga em volta de cada parte onde o jogador pode ter construído (assento, armadura, plataforma…). */
    private static final int BUILD_MARGIN = 6;

    /**
     * Blocos que o jogador colocou em cima do golem (o Sable deixa colocar bloco em corpos físicos, como nas naves do
     * Create Aeronautics). Eles andam grudados na parte; quando o golem desmonta, voltam ao mundo — nunca somem,
     * nem no golem da natureza.
     */
    private static void returnPlayerBlocks(ServerLevel level, PartState ps, ServerSubLevel sub) {
        for (BlockPos off : playerBlocks(ps, sub)) {
            BlockState bs = SablePhysics.getBlock(sub, off);
            returnToWorld(level, SablePhysics.worldPoint(sub, off), bs);
        }
    }

    /** Deslocamentos (do âncora) dos blocos da parte que não são do golem: foram colocados pelo jogador. */
    private static List<BlockPos> playerBlocks(PartState ps, ServerSubLevel sub) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos v : ps.geo.voxels) {
            minX = Math.min(minX, v.getX()); minY = Math.min(minY, v.getY()); minZ = Math.min(minZ, v.getZ());
            maxX = Math.max(maxX, v.getX()); maxY = Math.max(maxY, v.getY()); maxZ = Math.max(maxZ, v.getZ());
        }
        List<BlockPos> out = new ArrayList<>();
        BlockPos a = ps.geo.anchor;
        for (int x = minX - BUILD_MARGIN; x <= maxX + BUILD_MARGIN; x++)
            for (int y = minY - BUILD_MARGIN; y <= maxY + BUILD_MARGIN; y++)
                for (int z = minZ - BUILD_MARGIN; z <= maxZ + BUILD_MARGIN; z++) {
                    BlockPos v = new BlockPos(x, y, z);
                    if (ps.filled.containsKey(v)) continue;
                    BlockPos off = v.subtract(a);
                    BlockState bs = SablePhysics.getBlock(sub, off);
                    if (bs.isAir()) continue;
                    // decorações que o próprio golem cria (musgo, flores, copa) ficam em cima do corpo: não contam
                    if (!ps.geo.contains(v.below()) || !isGolemDecoration(bs)) out.add(off);
                }
        return out;
    }

    private static boolean isGolemDecoration(BlockState bs) {
        return bs.is(Blocks.MOSS_CARPET) || bs.is(Blocks.SHORT_GRASS) || bs.is(Blocks.POPPY) || bs.is(Blocks.DANDELION)
                || bs.is(Blocks.AZALEA_LEAVES) || bs.is(Blocks.FLOWERING_AZALEA_LEAVES) || bs.is(net.minecraft.tags.BlockTags.LEAVES)
                || dev.aetherfall.golems.compat.DynamicTreesCompat.isBranch(bs) || bs.is(Blocks.LANTERN) || bs.is(Blocks.SOUL_LANTERN);
    }

    /** Quantos blocos o jogador colocou em cima do golem (todas as partes). */
    /** O bloco mais alto da parte com ar em cima, como um jogador miraria nele (face de cima, coordenadas do plot). */
    public @Nullable net.minecraft.world.phys.BlockHitResult topFace(ServerLevel level, Part part) {
        PartState ps = parts.get(part);
        ServerSubLevel sub = ps == null || ps.subLevel == null ? null : SablePhysics.get(level, ps.subLevel);
        if (sub == null) return null;
        BlockPos best = null;
        for (BlockPos v : ps.filled.keySet()) {
            BlockPos off = v.subtract(ps.geo.anchor);
            if (!SablePhysics.getBlock(sub, off.above()).isAir()) continue;
            if (best == null || v.getY() > best.getY() || (v.getY() == best.getY() && Math.abs(v.getX()) + Math.abs(v.getZ()) < Math.abs(best.getX()) + Math.abs(best.getZ()))) best = v;
        }
        if (best == null) return null;
        BlockPos plot = sub.getPlot().getCenterBlock().offset(best.subtract(ps.geo.anchor));
        return new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(plot).add(0, 0.5, 0), Direction.UP, plot, false);
    }

    public int countPlayerBlocks(ServerLevel level) {
        int n = 0;
        for (PartState ps : parts.values()) {
            ServerSubLevel sub = SablePhysics.get(level, ps.subLevel);
            if (sub != null) n += playerBlocks(ps, sub).size();
        }
        return n;
    }

    /**
     * Devolve os blocos do golem ao terreno de um jeito arrumado: primeiro tapam os buracos em volta (de onde ele
     * arrancou blocos), do mais fundo e mais perto para fora; o que sobrar vira um montinho baixo e redondo no lugar
     * onde ele caiu. Nada fica flutuando nem espalhado.
     */
    private void tidyReturn(ServerLevel level, List<BlockState> pile) {
        BlockPos center = groundCenter();
        int r = Math.max(6, GolemConfig.PULL_RADIUS.get());
        int surface = surfaceLevel(level, center, r);
        // buracos: espaço vazio abaixo do chão normal com chão firme embaixo
        List<BlockPos> spots = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (dx * dx + dz * dz > r * r) continue;
            // só buracos abertos para cima (a cratera que ele cavou), não cavernas embaixo do chão
            int colTop = Ground.top(level, center.getX() + dx, center.getZ() + dz, surface + 1);
            for (int y = Math.max(colTop, surface - 8); y < surface; y++) {
                m.set(center.getX() + dx, y, center.getZ() + dz);
                // todo vazio abaixo do chão normal (o apoio é conferido na hora de pôr, camada por camada)
                if (!SablePhysics.isInPlotGrid(level, m) && level.getBlockState(m).canBeReplaced() && level.getFluidState(m).isEmpty()) spots.add(m.immutable());
            }
        }
        spots.sort(Comparator.comparingInt((BlockPos q) -> q.getY()).thenComparingDouble(q -> q.distSqr(center)));
        int i = 0;
        java.util.Collections.shuffle(pile, new Random(level.getGameTime()));
        java.util.Set<BlockPos> placed = new java.util.HashSet<>();
        // enche de baixo para cima: cada camada só depois da de baixo (um bloco precisa de apoio)
        boolean progress = true;
        while (i < pile.size() && progress) {
            progress = false;
            for (BlockPos q : spots) {
                if (i >= pile.size()) break;
                if (placed.contains(q) || !canFill(level, q)) continue;
                level.setBlock(q, pile.get(i++), Block.UPDATE_ALL);
                placed.add(q);
                progress = true;
            }
        }
        // o resto: montinho baixo e redondo em cima do chão, no lugar onde ele caiu
        for (int layer = 0; i < pile.size() && layer < 6; layer++) {
            int rad = 1 + (int) Math.ceil(Math.sqrt((pile.size() - i) / Math.PI));
            for (int dx = -rad; dx <= rad && i < pile.size(); dx++) for (int dz = -rad; dz <= rad && i < pile.size(); dz++) {
                if (dx * dx + dz * dz > rad * rad) continue;
                int top = Ground.top(level, center.getX() + dx, center.getZ() + dz, surface + layer + 2);
                BlockPos q = new BlockPos(center.getX() + dx, top, center.getZ() + dz);
                if (q.getY() > surface + layer || !canFill(level, q)) continue;
                level.setBlock(q, pile.get(i++), Block.UPDATE_ALL);
            }
        }
        for (; i < pile.size(); i++) Block.dropResources(pile.get(i), level, center.above());
        level.sendParticles(ParticleTypes.CLOUD, center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5, 30, r * 0.3, 0.5, r * 0.3, 0.02);
    }

    /** Dá para pôr um bloco aqui: vazio (ou planta), com chão firme embaixo e fora dos corpos físicos. */
    private static boolean canFill(ServerLevel level, BlockPos q) {
        if (SablePhysics.isInPlotGrid(level, q) || !level.getBlockState(q).canBeReplaced() || !level.getFluidState(q).isEmpty()) return false;
        return level.getBlockState(q.below()).isFaceSturdy(level, q.below(), net.minecraft.core.Direction.UP);
    }

    /** A altura do chão "normal" em volta (a mais comum entre as colunas): o que está acima disso é entulho. */
    private static int surfaceLevel(ServerLevel level, BlockPos center, int r) {
        Map<Integer, Integer> count = new HashMap<>();
        for (int dx = -r; dx <= r; dx += 2) for (int dz = -r; dz <= r; dz += 2) {
            int y = Ground.top(level, center.getX() + dx, center.getZ() + dz, center.getY() + 1);
            count.merge(y, 1, Integer::sum);
        }
        return count.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(center.getY() + 1);
    }

    static void returnToWorld(ServerLevel level, Vector3d at, BlockState bs) {
        BlockPos p = BlockPos.containing(at.x, at.y, at.z);
        // não deixa bloco flutuando: desce até achar apoio (no máximo 12 blocos)
        for (int k = 0; k < 12 && level.getBlockState(p.below()).canBeReplaced() && !SablePhysics.isInPlotGrid(level, p.below())
                && level.isInWorldBounds(p.below()); k++) p = p.below();
        if (level.getBlockState(p).canBeReplaced() && !SablePhysics.isInPlotGrid(level, p)) {
            level.setBlock(p, bs, Block.UPDATE_ALL);
        } else {
            Block.dropResources(bs, level, p);
        }
    }

    // ================================================================ salvar

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("state", state.name());
        tag.putString("kind", kind.name());
        tag.putDouble("scale", shape.scale);
        tag.putString("wood", wood);
        tag.putDouble("x", root.x);
        tag.putDouble("y", root.y);
        tag.putDouble("z", root.z);
        tag.putFloat("yaw", yaw);
        tag.putInt("collapse", collapseTimer);
        ListTag partList = new ListTag();
        for (PartState ps : parts.values()) {
            CompoundTag pt = new CompoundTag();
            pt.putString("part", ps.part.name());
            if (ps.subLevel != null) pt.putUUID("sub", ps.subLevel);
            ListTag blocks = new ListTag();
            for (var e : ps.filled.entrySet()) {
                CompoundTag b = new CompoundTag();
                b.put("v", NbtUtils.writeBlockPos(e.getKey()));
                b.put("s", NbtUtils.writeBlockState(e.getValue()));
                blocks.add(b);
            }
            pt.put("blocks", blocks);
            partList.add(pt);
        }
        tag.put("parts", partList);
        ListTag fl = new ListTag();
        for (FlyingBlock fb : flying) {
            CompoundTag f = new CompoundTag();
            if (fb.subLevel != null) f.putUUID("sub", fb.subLevel);
            if (fb.pos != null) { f.putDouble("px", fb.pos.x); f.putDouble("py", fb.pos.y); f.putDouble("pz", fb.pos.z); }
            f.put("s", NbtUtils.writeBlockState(fb.state));
            f.putString("part", fb.part.name());
            f.put("v", NbtUtils.writeBlockPos(fb.voxel));
            f.putDouble("ox", fb.origin.x);
            f.putDouble("oy", fb.origin.y);
            f.putDouble("oz", fb.origin.z);
            f.putInt("age", fb.age);
            fl.add(f);
        }
        tag.put("flying", fl);
        return tag;
    }

    public static GolemBody load(ServerLevel level, CompoundTag tag) {
        GolemBody b = new GolemBody(new Vector3d(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")), tag.getFloat("yaw"),
                tag.contains("scale") ? tag.getDouble("scale") : 1.0);
        try {
            b.state = State.valueOf(tag.getString("state"));
        } catch (IllegalArgumentException ignored) {}
        b.collapseTimer = tag.getInt("collapse");
        b.kind = GolemKind.byName(tag.getString("kind"));
        if (tag.contains("wood")) b.wood = tag.getString("wood");
        b.graceTicks = 200;
        var blocks = level.holderLookup(Registries.BLOCK);
        for (Tag t : tag.getList("parts", Tag.TAG_COMPOUND)) {
            CompoundTag pt = (CompoundTag) t;
            PartState ps;
            try {
                ps = b.parts.get(Part.valueOf(pt.getString("part")));
            } catch (IllegalArgumentException e) { continue; }
            if (pt.hasUUID("sub")) ps.subLevel = pt.getUUID("sub");
            for (Tag bt : pt.getList("blocks", Tag.TAG_COMPOUND)) {
                CompoundTag bc = (CompoundTag) bt;
                NbtUtils.readBlockPos(bc, "v").ifPresent(v -> ps.filled.put(v, NbtUtils.readBlockState(blocks, bc.getCompound("s"))));
            }
        }
        for (Tag t : tag.getList("flying", Tag.TAG_COMPOUND)) {
            CompoundTag f = (CompoundTag) t;
            FlyingBlock fb = new FlyingBlock();
            fb.subLevel = f.hasUUID("sub") ? f.getUUID("sub") : null;
            if (f.contains("px")) fb.pos = new Vector3d(f.getDouble("px"), f.getDouble("py"), f.getDouble("pz"));
            fb.state = NbtUtils.readBlockState(blocks, f.getCompound("s"));
            try {
                fb.part = Part.valueOf(f.getString("part"));
            } catch (IllegalArgumentException e) { continue; }
            fb.voxel = NbtUtils.readBlockPos(f, "v").orElse(b.parts.get(fb.part).geo.anchor);
            fb.origin = new Vector3d(f.getDouble("ox"), f.getDouble("oy"), f.getDouble("oz"));
            fb.age = f.getInt("age");
            b.flying.add(fb);
            b.parts.get(fb.part).assigned.add(fb.voxel);
        }
        return b;
    }
}
