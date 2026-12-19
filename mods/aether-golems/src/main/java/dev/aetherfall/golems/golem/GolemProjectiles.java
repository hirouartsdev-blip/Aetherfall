package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.physics.GolemMath;
import dev.aetherfall.golems.physics.SablePhysics;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.*;

/**
 * Coisas que o golem segura e arremessa: pedregulhos arrancados do chão e pedaços do próprio corpo.
 * Cada uma é um corpo físico do Sable com blocos de verdade. Enquanto está na mão, é puxada até o punho;
 * arremessada, voa até o alvo (a magia corrige um pouco a rota) e, ao acertar, causa dano em volta.
 * Depois de um tempo parada no chão, os blocos voltam a ser blocos do mundo.
 */
public final class GolemProjectiles {

    private static final int MAX_BLOCKS = 14;
    private static final int SETTLE_TICKS = 600;

    public static final class Held {
        final UUID subLevel;
        final Map<BlockPos, BlockState> blocks;
        final boolean bodyPart;
        /** Clava: árvore ou pilar arrancado. {@code grip} é onde a mão segura, {@code tip} a ponta. */
        boolean club;
        /** Arma de pedra feita na hora (espada, machado, martelo): some quando acaba. */
        boolean weapon;
        BlockPos grip = BlockPos.ZERO, tip = BlockPos.ZERO;
        /** Arma presa na mão: orientação da arma relativa ao antebraço (fica fixa, como parte da mão). */
        @Nullable org.joml.Quaterniond relToArm;
        int swings;
        boolean thrown, impacted;
        @Nullable UUID target;
        int age;
        int flightAge;

        Held(UUID subLevel, Map<BlockPos, BlockState> blocks, boolean bodyPart) {
            this.subLevel = subLevel;
            this.blocks = blocks;
            this.bodyPart = bodyPart;
        }
    }

    private @Nullable Held inHand;
    private final List<Held> flying = new ArrayList<>();

    public boolean holding() { return inHand != null; }

    /** O que está na mão agora (para não colidir com o corpo do golem). */
    public @Nullable UUID heldSubLevel() { return inHand == null ? null : inHand.subLevel; }

    public boolean holdingClub() { return inHand != null && inHand.club; }

    /** Quantas vezes a clava já bateu (ela quebra depois de algumas). */
    public int clubSwings() { return inHand == null ? 0 : inHand.swings; }

    public void clubSwung() { if (inHand != null) inHand.swings++; }

    /** O ponto mais baixo da coisa na mão, no mundo (onde ela encosta no chão primeiro). */
    public @Nullable Vec3 lowestPoint(ServerLevel level) {
        if (inHand == null) return null;
        ServerSubLevel s = SablePhysics.get(level, inHand.subLevel);
        if (s == null) return null;
        Vector3d best = null;
        for (BlockPos off : inHand.blocks.keySet()) {
            Vector3d w = SablePhysics.worldPoint(s, off);
            if (best == null || w.y < best.y) best = w;
        }
        return best == null ? null : new Vec3(best.x, best.y, best.z);
    }

    /** Segmento da clava no mundo: {mão, ponta}. */
    public @Nullable Vec3[] clubSegment(ServerLevel level) {
        if (inHand == null || !inHand.club) return null;
        ServerSubLevel s = SablePhysics.get(level, inHand.subLevel);
        if (s == null) return null;
        Vector3d g = SablePhysics.worldPoint(s, inHand.grip), t = SablePhysics.worldPoint(s, inHand.tip);
        return new Vec3[] { new Vec3(g.x, g.y, g.z), new Vec3(t.x, t.y, t.z) };
    }

    /**
     * Arranca uma árvore inteira (toras e folhas ligadas) perto de {@code near} para usar de clava.
     * Sem árvore por perto, arranca um pilar de terreno (2x2, uns 7 de fundo) do ponto onde a mão está.
     */
    public boolean uprootClub(ServerLevel level, GolemBody body, Vec3 near, Vec3 hand, double radius) {
        if (inHand != null) return false;
        if (!body.kind().grows()) { // golem de pedra: puxa blocos em volta e molda uma arma
            Held w = forgeWeapon(level, body, hand);
            if (w != null) { w.club = true; inHand = w; return true; }
        }
        Held h = uprootTree(level, body, near, radius);
        boolean tree = h != null;
        if (h == null) h = ripPillar(level, body, hand);
        if (h == null) return false;
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] clava: {} ({} blocos)", tree ? "árvore" : "pilar", h.blocks.size());
        h.club = true;
        inHand = h;
        return true;
    }

    private static @Nullable Held uprootTree(ServerLevel level, GolemBody body, Vec3 near, double radius) {
        BlockPos c = BlockPos.containing(near);
        // bases de tronco em volta (uma tora solta enterrada não conta: precisa ser uma árvore de pé)
        List<BlockPos> bases = new ArrayList<>();
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (dx * dx + dz * dz > radius * radius) continue;
            for (int dy = -6; dy <= 8; dy++) {
                BlockPos p = c.offset(dx, dy, dz);
                if (!isLog(level, body, p)) continue;
                while (isLog(level, body, p.below())) p = p.below();
                int h = 0;
                while (isLog(level, body, p.above(h))) h++;
                if (h >= 3 && !bases.contains(p)) bases.add(p);
                break;
            }
        }
        bases.sort(Comparator.comparingDouble(p -> p.distToCenterSqr(near)));
        if (bases.isEmpty()) return null;
        BlockPos best = bases.get(0);

        BlockPos base = best;
        List<BlockPos> picked = new ArrayList<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(base);
        seen.add(base);
        while (!queue.isEmpty() && picked.size() < 110) {
            BlockPos p = queue.poll();
            BlockState s = level.getBlockState(p);
            boolean log = isLog(level, body, p);
            boolean leaf = !log && s.is(net.minecraft.tags.BlockTags.LEAVES) && !SablePhysics.isInPlotGrid(level, p);
            if (!log && !leaf) continue;
            if (p.getY() < base.getY() || p.getY() - base.getY() > 16) continue;
            if (Math.abs(p.getX() - base.getX()) > 4 || Math.abs(p.getZ() - base.getZ()) > 4) continue;
            picked.add(p);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                // folha só espalha para os lados retos (não pega a floresta inteira)
                if (leaf && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 1) continue;
                BlockPos n = p.offset(dx, dy, dz);
                if (seen.add(n)) queue.add(n);
            }
        }
        long logs = picked.stream().filter(p -> isLog(level, body, p)).count();
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] árvore em {}: {} blocos, {} toras", base, picked.size(), logs);
        if (logs < 2) return null;
        BlockPos soil = base.below();
        BlockState soilState = level.getBlockState(soil);
        Held h = spawnFrom(level, base, picked, true);
        if (h == null) return null;
        // o Dynamic Trees põe um solo com raiz embaixo do tronco: volta a ser solo normal
        if (dev.aetherfall.golems.compat.DynamicTreesCompat.isRootySoil(soilState)) {
            level.setBlock(soil, dev.aetherfall.golems.compat.DynamicTreesCompat.plainSoil(soilState), Block.UPDATE_ALL);
        }
        // a ponta é a tora mais alta (o cabo é a base do tronco)
        BlockPos tip = BlockPos.ZERO;
        for (BlockPos off : h.blocks.keySet()) if (off.getY() > tip.getY() && off.getX() == 0 && off.getZ() == 0) tip = off;
        if (tip.equals(BlockPos.ZERO)) for (BlockPos off : h.blocks.keySet()) if (off.getY() > tip.getY()) tip = off;
        h.tip = tip;
        level.playSound(null, base, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 2.5f, 0.4f);
        level.playSound(null, base, SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 2.5f, 0.5f);
        level.playSound(null, base, SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.HOSTILE, 2.0f, 0.6f);
        return h;
    }

    private enum Weapon { SWORD, AXE, HAMMER }

    /** Forma da arma: cabo em (0,0,0) subindo em +Y; devolve as posições e a ponta. */
    private static List<BlockPos> weaponShape(Weapon w) {
        List<BlockPos> out = new ArrayList<>();
        switch (w) {
            case SWORD -> {
                for (int y = 0; y <= 1; y++) out.add(new BlockPos(0, y, 0));          // cabo
                for (int x = -1; x <= 1; x++) out.add(new BlockPos(x, 2, 0));         // guarda
                for (int y = 3; y <= 13; y++) for (int x = 0; x <= 1; x++) out.add(new BlockPos(x, y, 0)); // lâmina comprida
                out.add(new BlockPos(0, 14, 0));                                       // ponta
            }
            case AXE -> {
                for (int y = 0; y <= 10; y++) out.add(new BlockPos(0, y, 0));
                for (int y = 7; y <= 10; y++) for (int x = 1; x <= 3; x++) if (!(x == 3 && (y == 7 || y == 10))) out.add(new BlockPos(x, y, 0));
            }
            case HAMMER -> {
                for (int y = 0; y <= 8; y++) out.add(new BlockPos(0, y, 0));
                for (int y = 9; y <= 11; y++) for (int x = -2; x <= 2; x++) for (int z = -1; z <= 1; z++) out.add(new BlockPos(x, y, z));
            }
        }
        return out;
    }

    /**
     * Golem de pedra: os blocos da superfície em volta saltam do chão, voam até a mão e se juntam numa
     * espada, machado ou martelo de pedra. A arma some quando acaba (os blocos viram pó).
     */
    private static @Nullable Held forgeWeapon(ServerLevel level, GolemBody body, Vec3 hand) {
        Weapon w = Weapon.values()[level.random.nextInt(Weapon.values().length)];
        List<BlockPos> shape = weaponShape(w);
        BlockPos c = BlockPos.containing(hand);
        List<BlockPos> found = new ArrayList<>();
        for (int r = 1; r <= 8 && found.size() < shape.size(); r++) {
            for (int dx = -r; dx <= r && found.size() < shape.size(); dx++) for (int dz = -r; dz <= r && found.size() < shape.size(); dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int y = Ground.top(level, c.getX() + dx, c.getZ() + dz, hand.y) - 1;
                BlockPos p = new BlockPos(c.getX() + dx, y, c.getZ() + dz);
                if (rippable(level, body, p) && level.getBlockState(p.above()).isAir()) found.add(p);
            }
        }
        if (found.size() < shape.size() / 2) return null;
        List<BlockState> mats = new ArrayList<>();
        for (BlockPos p : found) {
            BlockState bs = level.getBlockState(p);
            mats.add(bs);
            level.levelEvent(2001, p, Block.getId(bs));
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            // rastro do bloco até a mão
            Vec3 a = Vec3.atCenterOf(p);
            for (int i = 1; i <= 4; i++) {
                Vec3 q = a.lerp(hand, i / 5.0);
                level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, bs), q.x, q.y, q.z, 2, 0.15, 0.15, 0.15, 0);
            }
        }
        BlockPos origin = BlockPos.containing(hand.x, hand.y + 1, hand.z);
        UUID sub;
        try {
            sub = SablePhysics.spawnBlockBody(level, origin, mats.get(0));
        } catch (RuntimeException ex) { sub = null; }
        ServerSubLevel s = SablePhysics.get(level, sub);
        if (s == null) {
            for (int i = 0; i < found.size(); i++) level.setBlock(found.get(i), mats.get(i), Block.UPDATE_ALL);
            return null;
        }
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        Set<Long> chunks = new HashSet<>();
        BlockPos tip = BlockPos.ZERO;
        int i = 0;
        for (BlockPos off : shape) {
            BlockState bs = mats.get(i++ % mats.size());
            if (!off.equals(BlockPos.ZERO)) SablePhysics.setBlock(s, off, bs, chunks);
            blocks.put(off, bs);
            if (off.getX() == 0 && off.getZ() == 0 && off.getY() > tip.getY()) tip = off;
        }
        Held h = new Held(sub, blocks, false);
        h.tip = tip;
        h.weapon = true;
        level.playSound(null, origin, SoundEvents.STONE_PLACE, SoundSource.HOSTILE, 2.5f, 0.5f);
        level.playSound(null, origin, SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 1.0f, 0.6f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, hand.x, hand.y + 2, hand.z, 20, 0.8, 2.0, 0.8, 0.05);
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] arma de pedra: {} ({} blocos)", w, blocks.size());
        return h;
    }

    /** Armas de pedra que acabaram: somem no próximo tick (precisa do mundo para tirar o corpo). */
    private final List<UUID> vanishing = new ArrayList<>();

    /** Quantos golpes a coisa na mão aguenta (arma de pedra some antes da clava). */
    public int clubBreakAt() { return inHand != null && inHand.weapon ? 3 : 5; }

    private static boolean isLog(ServerLevel level, GolemBody body, BlockPos p) {
        if (!level.isLoaded(p) || SablePhysics.isInPlotGrid(level, p) || body.isUnderFeet(p)) return false;
        BlockState s = level.getBlockState(p);
        return s.is(net.minecraft.tags.BlockTags.LOGS) || dev.aetherfall.golems.compat.DynamicTreesCompat.isBranch(s);
    }

    private static @Nullable Held ripPillar(ServerLevel level, GolemBody body, Vec3 hand) {
        BlockPos c = BlockPos.containing(hand);
        BlockPos top = null;
        for (int dy = 2; dy >= -4 && top == null; dy--) {
            BlockPos p = c.offset(0, dy, 0);
            if (rippable(level, body, p)) top = p;
        }
        if (top == null) return null;
        List<BlockPos> picked = new ArrayList<>();
        for (int dy = 0; dy > -7; dy--) {
            for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++) {
                BlockPos p = top.offset(dx, dy, dz);
                if (rippable(level, body, p)) picked.add(p);
            }
        }
        if (picked.size() < 6) return null;
        Held h = spawnFrom(level, top, picked, false);
        if (h == null) return null;
        BlockPos tip = BlockPos.ZERO;
        for (BlockPos off : h.blocks.keySet()) if (off.getY() < tip.getY()) tip = off;
        h.tip = tip;
        level.playSound(null, top, SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 2.5f, 0.4f);
        level.playSound(null, top, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 2.5f, 0.4f);
        return h;
    }

    /** Cria o corpo físico com os blocos escolhidos (o primeiro bloco fica em {@code origin}) e tira eles do mundo. */
    private static @Nullable Held spawnFrom(ServerLevel level, BlockPos origin, List<BlockPos> picked, boolean persistLeaves) {
        // guarda os blocos e tira do mundo ANTES de criar o corpo (senão ele nasce dentro do terreno e é cuspido longe)
        Map<BlockPos, BlockState> states = new LinkedHashMap<>();
        for (BlockPos p : picked) {
            BlockState bs = dev.aetherfall.golems.compat.DynamicTreesCompat.stableLeaves(level.getBlockState(p));
            if (persistLeaves && bs.hasProperty(BlockStateProperties.PERSISTENT)) bs = bs.setValue(BlockStateProperties.PERSISTENT, true);
            states.put(p, bs);
        }
        int i = 0;
        for (Map.Entry<BlockPos, BlockState> e : states.entrySet()) {
            if (i++ % 3 == 0) level.levelEvent(2001, e.getKey(), Block.getId(e.getValue()));
            level.setBlock(e.getKey(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        BlockState first = states.get(origin);
        UUID sub;
        try {
            sub = SablePhysics.spawnBlockBody(level, origin, first);
        } catch (RuntimeException ex) {
            sub = null;
        }
        if (sub == null) {
            // não deu: devolve tudo para o lugar
            states.forEach((p, bs) -> level.setBlock(p, bs, Block.UPDATE_ALL));
            return null;
        }
        ServerSubLevel s = SablePhysics.get(level, sub);
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        Set<Long> chunks = new HashSet<>();
        for (Map.Entry<BlockPos, BlockState> e : states.entrySet()) {
            BlockPos off = e.getKey().subtract(origin);
            if (!off.equals(BlockPos.ZERO) && s != null) SablePhysics.setBlock(s, off, e.getValue(), chunks);
            blocks.put(off, e.getValue());
        }
        return new Held(sub, blocks, false);
    }

    /**
     * Arranca um pedregulho do terreno em volta de {@code at} (blocos sólidos ligados, até {@value #MAX_BLOCKS}),
     * nunca de embaixo dos pés do golem. Devolve false se não houver nada para arrancar.
     */
    public boolean ripBoulder(ServerLevel level, GolemBody body, Vec3 at) {
        if (inHand != null) return false;
        BlockPos start = null;
        BlockPos c = BlockPos.containing(at);
        // procura o chão perto do ponto
        for (int dy = 2; dy >= -4 && start == null; dy--) {
            BlockPos p = c.offset(0, dy, 0);
            if (rippable(level, body, p)) start = p;
        }
        if (start == null) return false;

        List<BlockPos> picked = new ArrayList<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && picked.size() < MAX_BLOCKS) {
            BlockPos p = queue.poll();
            if (!rippable(level, body, p)) continue;
            if (p.distSqr(start) > 2.3 * 2.3 || start.getY() - p.getY() > 1) continue;
            picked.add(p);
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (seen.add(n)) queue.add(n);
            }
        }
        if (picked.isEmpty()) return false;

        Held held = spawnFrom(level, start, picked, false);
        if (held == null) return false;
        level.playSound(null, start, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 2.0f, 0.5f);
        level.playSound(null, start, SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 2.0f, 0.5f);
        inHand = held;
        return true;
    }

    private static boolean rippable(ServerLevel level, GolemBody body, BlockPos p) {
        if (!level.isLoaded(p) || SablePhysics.isInPlotGrid(level, p)) return false;
        BlockState s = level.getBlockState(p);
        if (s.isAir() || !s.getFluidState().isEmpty() || !s.isSolid() || s.hasBlockEntity()) return false;
        float h = s.getDestroySpeed(level, p);
        if (h < 0 || h > GolemConfig.BLOCK_MAX_HARDNESS.get()) return false;
        if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || s.hasProperty(BlockStateProperties.BED_PART)) return false;
        return !body.isUnderFeet(p);
    }

    /** Segura um pedaço do próprio corpo (já solto) para arremessar. */
    public void holdBodyPart(GolemBody.Detached part) {
        if (inHand != null) return;
        inHand = new Held(part.subLevel(), part.blocks(), true);
    }

    /** Membro cortado (Zoltraak na junta): cai solto com a física e, parado, vira blocos do mundo. */
    public void dropSevered(GolemBody.Detached part) {
        Held h = new Held(part.subLevel(), part.blocks(), true);
        h.thrown = true;
        h.impacted = true;
        flying.add(h);
    }

    /** Arremessa o que estiver na mão na direção do alvo. */
    public void throwAt(ServerLevel level, LivingEntity target) {
        if (inHand == null) return;
        inHand.thrown = true;
        inHand.target = target.getUUID();
        flying.add(inHand);
        ServerSubLevel s = SablePhysics.get(level, inHand.subLevel);
        if (s != null) {
            Vector3d pos = new Vector3d(SablePhysics.pose(s).position());
            Vec3 aim = target.position().add(0, target.getBbHeight() * 0.5, 0);
            Vector3d dir = new Vector3d(aim.x - pos.x, aim.y - pos.y, aim.z - pos.z);
            double d = dir.length();
            dir.normalize().mul(Math.min(28, 10 + d * 0.8)).add(0, Math.min(8, d * 0.15), 0);
            SablePhysics.push(level, s, dir.sub(SablePhysics.linearVelocity(s)), new Vector3d(1.5, 0.5, 1.0));
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.0f, 0.4f);
        }
        inHand = null;
    }

    private @Nullable org.joml.Quaterniond armOri;
    public void setArmOrientation(@Nullable org.joml.Quaterniond q) { armOri = q; }

    /** Solta o que estiver na mão (sem arremessar). */
    public void drop() {
        if (inHand == null) return;
        if (inHand.weapon) { vanishing.add(inHand.subLevel); inHand = null; return; }
        inHand.thrown = true;
        inHand.impacted = true;
        flying.add(inHand);
        inHand = null;
    }

    public void tick(ServerLevel level, GolemCoreEntity core, GolemBody body, @Nullable Vector3d hand, @Nullable Vector3d[] arm) {
        for (UUID id : vanishing) { // a arma de pedra vira pó
            ServerSubLevel vs = SablePhysics.get(level, id);
            if (vs == null) continue;
            Vector3d p = new Vector3d(SablePhysics.pose(vs).position());
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, p.x, p.y, p.z, 40, 1.2, 2.5, 1.2, 0.03);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, p.x, p.y, p.z, 20, 1.0, 2.0, 1.0, 0.05);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 2.0f, 0.5f);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.HOSTILE, 1.5f, 0.6f);
            SablePhysics.remove(vs);
        }
        vanishing.clear();
        // na mão: puxa o pedregulho até o punho
        if (inHand != null) {
            ServerSubLevel s = SablePhysics.get(level, inHand.subLevel);
            if (s == null) {
                inHand = null;
            } else if (hand == null) {
                drop();
            } else if ((inHand.weapon || inHand.club) && arm != null && armOri != null) {
                // arma de pedra, árvore ou pilar: tudo empunhado igual, cabo no punho e firme na mão
                inHand.age++;
                lockToArm(level, s, inHand, arm, armOri);
            } else if (inHand.club && arm != null) {
                inHand.age++;
                steerClub(level, s, inHand, arm);
            } else {
                inHand.age++;
                Vector3d pos = new Vector3d(SablePhysics.pose(s).position());
                Vector3d to = new Vector3d(hand).sub(pos);
                double dist = to.length();
                if (dist > 2.5) {
                    // preso no chão ou enganchado: atravessa tudo e vai direto para a mão
                    SablePhysics.teleport(level, s, new Vector3d(pos).add(new Vector3d(to).mul(Math.min(1.0, 3.0 / dist))));
                    level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, pos.x, pos.y, pos.z, 6, 0.6, 0.6, 0.6, 0.02);
                                    }
                Vector3d vDes = dist > 1e-6 ? new Vector3d(to).mul(Math.min(25, dist * 5) / dist) : new Vector3d();
                Vector3d dv = GolemMath.clampLength(vDes.sub(SablePhysics.linearVelocity(s)), 8);
                Vector3d dw = SablePhysics.angularVelocity(s).mul(-0.3);
                SablePhysics.push(level, s, dv, dw);
            }
        }
        // voando ou no chão
        Iterator<Held> it = flying.iterator();
        while (it.hasNext()) {
            Held h = it.next();
            ServerSubLevel s = SablePhysics.get(level, h.subLevel);
            if (s == null) { it.remove(); continue; }
            h.flightAge++;
            Vector3d pos = new Vector3d(SablePhysics.pose(s).position());
            LivingEntity tg = h.target == null ? null : (level.getEntity(h.target) instanceof LivingEntity le ? le : null);
            if (!h.impacted && tg != null && h.flightAge < 80) {
                Vec3 aim = GolemCombat.centerOf(level, tg);
                Vector3d to = new Vector3d(aim.x - pos.x, aim.y - pos.y, aim.z - pos.z);
                double d = to.length();
                double speed = SablePhysics.linearVelocity(s).length();
                // um golem é grande: bate no corpo dele bem antes de chegar no núcleo
                boolean golemHit = tg instanceof GolemCoreEntity && d < 6.5;
                boolean landedNear = h.flightAge > 10 && speed < 4 && d < 7; // caiu do lado: o tranco pega mesmo assim
                if (golemHit || tg.getBoundingBox().inflate(3.0).contains(pos.x, pos.y, pos.z) || d < 3.5 || landedNear) {
                    impact(level, core, new Vec3(pos.x, pos.y, pos.z), h);
                    h.impacted = true;
                } else if (h.flightAge > 3) {
                    // a magia corrige a rota aos poucos
                    Vector3d vDes = new Vector3d(to).mul(26 / Math.max(d, 1e-3));
                    SablePhysics.push(level, s, GolemMath.clampLength(vDes.sub(SablePhysics.linearVelocity(s)), 4.0), new Vector3d());
                }
                if (h.flightAge % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 2, 0.4, 0.4, 0.4, 0.01);
            } else if (!h.impacted && h.flightAge >= 80) {
                h.impacted = true;
            }
            if (h.flightAge > SETTLE_TICKS) {
                settle(level, body, s, h);
                it.remove();
            }
        }
    }

    /**
     * A clava fica com o cabo no punho e apontando na direção do antebraço (cotovelo → punho), como se o golem
     * a segurasse de verdade: controla a posição do cabo e a rotação ao mesmo tempo.
     */
    /**
     * A arma de pedra é construída junto com a mão: ela segue o antebraço como se fosse parte dele,
     * sem balançar solta. Na primeira vez guarda o ângulo da arma em relação ao antebraço; depois
     * só repete esse ângulo e põe o cabo logo além do punho.
     */
    private static void lockToArm(ServerLevel level, ServerSubLevel s, Held h, Vector3d[] arm, org.joml.Quaterniond forearm) {
        Vector3d elbow = arm[0], fist = arm[1];
        Vector3d want = new Vector3d(fist).sub(elbow);
        if (want.lengthSquared() < 1e-6) return;
        want.normalize();
        if (h.relToArm == null) {
            if (h.weapon) {
                // empunhadura de verdade, sempre igual (no espaço do antebraço: -Y = do cotovelo para o punho,
                // +Z = frente da mão): o cabo (+Y da arma) sai do punho seguindo o antebraço, e a cabeça do martelo,
                // o fio do machado e o gume da espada (+X da arma) ficam no plano do golpe, virados para baixo/frente
                // — com o braço esticado à frente o martelo fica de cabeça em pé, como na referência
                // segura como gente: o cabo sai do punho para a FRENTE da mão (+Z do antebraço), atravessado no
                // braço. Com o braço para baixo a arma aponta para a frente; erguendo o braço ela vai para cima e para
                // trás, e na descida a cabeça vem por cima e bate na frente. Cabeça/fio (+X da arma) ao longo do braço,
                // para baixo: o fio do machado e a face do martelo batem primeiro
                h.relToArm = new org.joml.Quaterniond().setFromNormalized(new org.joml.Matrix3d(
                        new Vector3d(0, -1, 0), new Vector3d(0, 0, 1), new Vector3d(-1, 0, 0)));
            } else {
                // árvore ou pilar: o tronco (cabo → ponta) segue o antebraço
                Vector3d along = new Vector3d(h.tip.getX() - h.grip.getX(), h.tip.getY() - h.grip.getY(), h.tip.getZ() - h.grip.getZ());
                if (along.lengthSquared() < 1e-6) along.set(0, 1, 0);
                along.normalize();
                h.relToArm = new org.joml.Quaterniond().rotationTo(along.x, along.y, along.z, 0, 0, 1);
            }
        }
        org.joml.Quaterniond ori = new org.joml.Quaterniond(forearm).mul(h.relToArm).normalize();
        // o cabo começa logo à frente do punho, na direção em que a arma aponta
        Vector3d handle = ori.transform(new Vector3d(h.tip.getX() - h.grip.getX(), h.tip.getY() - h.grip.getY(), h.tip.getZ() - h.grip.getZ()));
        if (handle.lengthSquared() < 1e-6) handle.set(want); else handle.normalize();
        Vector3d gripTarget = new Vector3d(handle).mul(1.2).add(fist);
        var pose = SablePhysics.pose(s);
        Vector3d local = SablePhysics.plotPoint(s, h.grip).sub(pose.rotationPoint());
        Vector3d pos = gripTarget.sub(ori.transform(local));
        SablePhysics.teleport(level, s, pos, ori);
        SablePhysics.drive(level, s, new Vector3d(), 1000.0, new Vector3d(), 1000.0);
    }

    private static void steerClub(ServerLevel level, ServerSubLevel s, Held h, Vector3d[] arm) {
        Vector3d elbow = arm[0], fist = arm[1];
        Vector3d want = new Vector3d(fist).sub(elbow);
        if (want.lengthSquared() < 1e-6) return;
        want.normalize();
        Vector3d grip = SablePhysics.worldPoint(s, h.grip), tip = SablePhysics.worldPoint(s, h.tip);
        Vector3d cur = new Vector3d(tip).sub(grip);
        if (cur.lengthSquared() < 1e-6) return;
        cur.normalize();
        // rotação que leva a direção atual da clava até a do antebraço
        Vector3d axis = new Vector3d(cur).cross(want);
        double sin = axis.length(), cos = cur.dot(want);
        double angle = Math.atan2(sin, cos);
        Vector3d wDes = sin > 1e-6 ? axis.mul(angle / sin) : new Vector3d();
        wDes = GolemMath.clampLength(wDes.mul(7.0), 9.0);
        // o cabo fica um pouco além do punho, para a clava não encostar no próprio corpo do golem
        Vector3d target = new Vector3d(want).mul(2.5).add(fist);
        Vector3d vGrip = GolemMath.clampLength(new Vector3d(target).sub(grip).mul(6.0), 30);
        Vector3d com = new Vector3d(SablePhysics.pose(s).position());
        // velocidade do centro = velocidade do cabo − w × (cabo − centro)
        Vector3d vCom = new Vector3d(vGrip).sub(new Vector3d(wDes).cross(new Vector3d(grip).sub(com)));
        SablePhysics.drive(level, s, vCom, 12, wDes, 6);
    }

    private void impact(ServerLevel level, GolemCoreEntity core, Vec3 at, Held h) {
        float dmg = (float) (GolemConfig.PUNCH_DAMAGE.get() * (h.bodyPart ? 1.8 : h.club ? 2.0 : 1.5));
        Entity owner = SummonManager.getOwner(core);
        java.util.Set<LivingEntity> struck = new java.util.HashSet<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(3.5))) {
            if (e == core || e == owner || e instanceof GolemCoreEntity) continue;
            if (owner != null && SummonManager.getOwner(e) == owner) continue;
            if (e.hurt(level.damageSources().mobAttack(core), dmg)) {
                Vec3 away = e.position().subtract(at).multiply(1, 0, 1);
                if (away.lengthSqr() < 1e-4) away = new Vec3(0, 0, 1);
                away = away.normalize().scale(1.5);
                e.push(away.x, 0.6, away.z);
                e.hurtMarked = true;
                struck.add(e);
            }
        }
        ImpactPush.push(level, core, at, 3.5, 7.0, h.club ? 0.9 : 0.7, struck);
        // golem contra golem: o que ele arremessa arranca blocos do corpo do outro
        GolemCombat.hitGolems(level, core, h.target, at, 3.5, h.club ? 1.5 : 1.2, new Vec3(0, 0.2, 0), dmg, null);
        // o que estava no caminho (parede, árvore) trinca ou quebra; o chão embaixo só desalinha
        BlockDamage.hitAround(level, core, at, 2.2, net.minecraft.util.Mth.floor(at.y), h.club ? 5 : 3, 1.0f);
        GroundShatter.burst(level, at, 0.5, h.club ? 5.0 : 4.0, 0.9f);
        BlockState any = h.blocks.values().stream().findFirst().orElse(Blocks.STONE.defaultBlockState());
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, any), at.x, at.y, at.z, 60, 1.2, 1.2, 1.2, 0.3);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 2, 0.5, 0.5, 0.5, 0);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.5f, 0.7f);
        dev.aetherfall.golems.net.CameraShake.send(level, at.x, at.y, at.z, 0.8f, 36f);
    }

    /** Depois de parado, o pedregulho volta a ser blocos do mundo (o pedaço do golem da natureza vira folhas). */
    private static void settle(ServerLevel level, GolemBody body, ServerSubLevel s, Held h) {
        for (Map.Entry<BlockPos, BlockState> e : h.blocks.entrySet()) {
            BlockState bs = SablePhysics.getBlock(s, e.getKey());
            if (bs.isAir()) continue;
            Vector3d w = SablePhysics.worldPoint(s, e.getKey());
            if (body.kind().vanishes() && h.bodyPart) {
                level.sendParticles(ParticleTypes.CHERRY_LEAVES, w.x, w.y, w.z, 2, 0.4, 0.4, 0.4, 0.02);
            } else {
                GolemBody.returnToWorld(level, w, bs);
            }
        }
        SablePhysics.remove(s);
    }

    /** O golem morreu ou desmontou: o que estiver na mão cai. */
    public void releaseAll() {
        drop();
    }
}
