package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.economy.Farm;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Faz a coleta de madeira acontecer no mundo: para cada tronco que a aldeia coletou no papel
 * ({@link Farm#fellDebt()}), uma árvore natural de verdade é derrubada e replantada na hora.
 *
 * <ul>
 *   <li>Só com os chunks carregados; nunca carrega nada.</li>
 *   <li>Com um coletor da aldeia por perto (corpo no mundo), ele vai andando até a árvore e corta.
 *       Sem coletor, a árvore só é derrubada se nenhum jogador estiver a menos de 32 blocos dela
 *       (ninguém vê árvore sumir do nada).</li>
 *   <li>Árvores com construção a até 5 blocos, ou com folhas postas por jogador, nunca são cortadas.</li>
 *   <li>Mudas plantadas pela aldeia e ainda crescendo não podem passar de 30% das árvores da área:
 *       a partir daí a aldeia espera crescerem.</li>
 * </ul>
 */
public final class WoodCutter {
    /** Mudas crescendo / árvores maduras na área: acima disso, ninguém corta. */
    public static final float MAX_YOUNG_FRACTION = 0.30f;
    static final int TREES_PER_PASS = 2;
    static final int MAX_SEARCH_CHUNKS = 64;
    static final int CORE = 8;
    static final long ASSIGNMENT_TIMEOUT = 2400;
    static final double WITNESS_DISTANCE = 32;

    private final MinecraftServer server;
    private final WorldSim sim;
    private int cursor;
    private final Map<UUID, Assignment> assignments = new HashMap<>();
    private final Map<UUID, String> status = new HashMap<>();

    private record Assignment(BlockPos base, UUID persona, long since) {}

    public WoodCutter(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:woodcut", 40, 11, this::pass);
    }

    /** O que está acontecendo com a madeira do assentamento (para {@code /lwe settlement info}). */
    public String status(Settlement s) {
        return status.getOrDefault(s.id(), "");
    }

    private boolean pass(long tick, Budget budget) {
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        int felled = 0;
        for (int n = 0; n < all.size() && felled < TREES_PER_PASS; n++) {
            if (!budget.hasTime()) return false;
            Settlement s = all.get((cursor + n) % all.size());
            if (s.farm().fellDebt().isEmpty() && s.farm().saplings().isEmpty()) continue;
            felled += work(s, tick);
        }
        if (!all.isEmpty()) cursor = (cursor + 1) % all.size();
        return true;
    }

    int work(Settlement s, long tick) {
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level == null) return 0;
        BlockPos center = DimensionKeys.blockPos(s.center());
        if (level.getChunkSource().getChunkNow(center.getX() >> 4, center.getZ() >> 4) == null) return 0;
        pruneSaplings(level, s);
        if (s.farm().fellDebt().isEmpty()) return 0;
        Assignment a = assignments.get(s.id());
        if (a != null) {
            if (tick - a.since() < ASSIGNMENT_TIMEOUT && bodyFor(s, a.persona()).isPresent()) return 0;
            assignments.remove(s.id());
            bodyFor(s, a.persona()).ifPresent(CivilianBody::clearTreeTarget);
        }
        List<BlockPos> bases = search(level, s, center);
        int young = s.farm().saplings().size();
        if (young >= Math.max(1, Math.ceil(MAX_YOUNG_FRACTION * bases.size()))) {
            status.put(s.id(), young + " mudas crescendo para " + bases.size() + " árvores: esperando crescerem");
            return 0;
        }
        bases.sort(Comparator.comparingDouble(b -> b.distSqr(center)));
        int tries = 0;
        for (BlockPos base : bases) {
            if (++tries > 8) break;
            Optional<Trees.Tree> tree = Trees.at(level, base);
            if (tree.isEmpty() || !s.farm().fellDebt().containsKey(tree.get().log())) continue;
            Optional<CivilianBody> worker = gatherer(s, level);
            if (worker.isPresent()) {
                worker.get().assignTree(base);
                assignments.put(s.id(), new Assignment(base, worker.get().persona().get().id(), tick));
                status.put(s.id(), "coletor indo cortar a árvore em " + base.toShortString());
                return 0;
            }
            if (level.getNearestPlayer(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, WITNESS_DISTANCE, false) != null) continue;
            fell(level, s, tree.get());
            return 1;
        }
        status.put(s.id(), "nenhuma árvore natural livre de construções na área carregada");
        return 0;
    }

    /** O coletor chegou e cortou (chamado pela IA do corpo). */
    public boolean fellBy(CivilianBody body, BlockPos base) {
        body.clearTreeTarget();
        Settlement s = body.sim().flatMap(w -> body.persona().flatMap(w::homeOf)).orElse(null);
        if (s == null) return false;
        assignments.remove(s.id());
        if (!(body.level() instanceof ServerLevel level)) return false;
        Optional<Trees.Tree> tree = Trees.at(level, base);
        if (tree.isEmpty() || !s.farm().fellDebt().containsKey(tree.get().log())) return false;
        fell(level, s, tree.get());
        return true;
    }

    private void fell(ServerLevel level, Settlement s, Trees.Tree t) {
        int logs = Trees.fellAndReplant(level, t);
        s.farm().felled(t.log(), logs);
        for (BlockPos p : t.plantAt()) if (Trees.isSapling(level.getBlockState(p))) s.farm().planted(p.asLong());
        status.put(s.id(), "derrubou e replantou " + t.log().path() + " (" + logs + " blocos) em " + t.base().toShortString());
        LweServer.get().ifPresent(LweServer::markDirty);
        LivingWorld.LOG.debug("Living World: {} derrubou {} em {} e replantou {}", s.name(), t.log(), t.base(), t.plantAt());
    }

    /** Muda que já virou árvore (ou foi destruída) sai da lista; só olha o que está carregado. */
    private static void pruneSaplings(ServerLevel level, Settlement s) {
        for (Long l : List.copyOf(s.farm().saplings())) {
            BlockPos p = BlockPos.of(l);
            if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;
            if (!Trees.isSapling(level.getBlockState(p))) s.farm().grownOrGone(l);
        }
    }

    /** Bases de árvores na área de coleta (amostra 4×4 colunas por chunk carregado, do mais perto ao mais longe). */
    static List<BlockPos> search(ServerLevel level, Settlement s, BlockPos center) {
        int reach = Math.max(s.radius(), LweConfig.WOOD_REACH.get());
        int r = (reach + 15) >> 4;
        ChunkPos c = new ChunkPos(center);
        List<ChunkPos> chunks = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) chunks.add(new ChunkPos(c.x + dx, c.z + dz));
        chunks.sort(Comparator.comparingInt(p -> (p.x - c.x) * (p.x - c.x) + (p.z - c.z) * (p.z - c.z)));
        Set<BlockPos> bases = new LinkedHashSet<>();
        int seen = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (ChunkPos cp : chunks) {
            if (seen >= MAX_SEARCH_CHUNKS) break;
            LevelChunk chunk = level.getChunkSource().getChunkNow(cp.x, cp.z);
            if (chunk == null) continue;
            seen++;
            for (int i = 0; i < 16; i++) {
                int x = cp.getMinBlockX() + (i & 3) * 4 + 1, z = cp.getMinBlockZ() + (i >> 2) * 4 + 1;
                double dx = x - center.getX(), dz = z - center.getZ();
                double d2 = dx * dx + dz * dz;
                if (d2 > (double) reach * reach || d2 < CORE * CORE) continue;
                int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
                for (int y = top; y > top - 24; y--) {
                    if (Trees.isWood(chunk.getBlockState(p.set(x, y, z)))) {
                        Trees.baseBelow(level, p.immutable()).ifPresent(bases::add);
                        break;
                    }
                }
            }
        }
        return new ArrayList<>(bases);
    }

    private Optional<CivilianBody> gatherer(Settlement s, ServerLevel level) {
        var emb = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (emb == null) return Optional.empty();
        for (UUID id : s.residentList()) {
            Optional<CivilianBody> b = emb.body(id).filter(x -> x instanceof CivilianBody).map(x -> (CivilianBody) x)
                    .filter(x -> x.level() == level && x.isAlive() && x.treeTarget() == null)
                    .filter(x -> x.profession().map(ProfessionDef::work).orElse(null) == WorkKind.GATHER);
            if (b.isPresent()) return b;
        }
        return Optional.empty();
    }

    private Optional<CivilianBody> bodyFor(Settlement s, UUID persona) {
        return LweServer.get().flatMap(LweServer::embodiment).flatMap(e -> e.body(persona))
                .filter(x -> x instanceof CivilianBody c && c.isAlive() && c.treeTarget() != null).map(x -> (CivilianBody) x);
    }
}
