package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;

/**
 * Estradas da vila: da porta de cada construção pronta até a estrada mais perto (ou o centro da vila).
 *
 * <p>O caminho é escolhido só por chão carregado e natural, sem atravessar construções, subindo no máximo um
 * bloco por passo. Depois os construtores "passam a pá": cortam ou enchem até 2 blocos para o perfil ficar
 * suave, tiram o mato, viram a terra em caminho de terra e põem escada de pedra onde o caminho sobe um degrau
 * (e na frente de uma porta mais alta que o chão). Escada gasta pedregulho do estoque da vila; sem pedra, o
 * degrau fica sem escada.
 *
 * <p>Nunca mexe em bloco que não é natural (obra de jogador, árvore, água) nem em chunk descarregado; espera
 * o jogador sair de cima do bloco. O progresso fica no save ({@link Settlement#roads()} e
 * {@link Settlement#roaded()}); a obra em andamento é refeita do mundo depois de reiniciar.
 */
public final class RoadBuilder {
    /** Corte ou aterro máximo por bloco de estrada. */
    static final int MAX_CUT_FILL = 2;
    /** Nós que a busca de caminho pode abrir (limita o custo). */
    static final int SEARCH_NODES = 6000;
    /** Folga em volta da porta e do destino onde o caminho pode passar. */
    static final int MARGIN = 12;
    /** Blocos de estrada por passada (uma passada a cada 2 segundos). */
    static final int PER_PASS = 3;

    private final MinecraftServer server;
    private final WorldSim sim;
    private final java.util.function.Function<Key, Optional<Blueprint>> blueprints;
    private final Map<UUID, Job> jobs = new HashMap<>();
    private int cursor;

    /** Caminho escolhido: colunas na ordem, chão de agora e altura final de cada uma. */
    static final class Job {
        final UUID building;
        final List<int[]> cells;   // {x, z}
        final int[] target;        // altura do chão (último bloco sólido) de cada coluna
        final int doorFloor;       // altura do piso da porta (o primeiro bloco tem de ficar logo abaixo)
        final Direction toDoor;    // da primeira coluna para a porta
        int next;

        Job(UUID building, List<int[]> cells, int[] target, int doorFloor, Direction toDoor) {
            this.building = building;
            this.cells = cells;
            this.target = target;
            this.doorFloor = doorFloor;
            this.toDoor = toDoor;
        }
    }

    public RoadBuilder(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        this.blueprints = plan -> LweServer.get().flatMap(x -> x.blueprintBlocks(plan));
        scheduler.register("livingworld:roads", 40, 13, this::pass);
    }

    /** Para teste: sem agenda, com as plantas dadas. */
    RoadBuilder(WorldSim sim, java.util.function.Function<Key, Optional<Blueprint>> blueprints) {
        this.server = null;
        this.sim = sim;
        this.blueprints = blueprints;
    }

    /** Blocos de estrada que a vila já fez. */
    public static int count(Settlement s) { return s.roads().size(); }

    private boolean pass(long now, Budget budget) {
        if (!LweConfig.BUILDING_ENABLED.get()) return true;
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        if (all.isEmpty()) return true;
        Settlement s = all.get(cursor++ % all.size());
        if (!budget.hasTime() || s.abandoned()) return true;
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level != null) work(level, s, PER_PASS, now);
        return true;
    }

    /** Avança a estrada de uma vila; devolve quantos blocos de estrada fez. */
    public int work(ServerLevel level, Settlement s, int quota, long now) {
        Job job = jobs.get(s.id());
        if (job == null) {
            job = plan(level, s).orElse(null);
            if (job == null) return 0;
            jobs.put(s.id(), job);
        }
        int done = 0;
        while (done < quota && job.next < job.cells.size()) {
            Boolean ok = placeCell(level, s, job, job.next, now);
            if (ok == null) break;   // jogador em cima ou chunk saiu: tenta de novo depois
            job.next++;
            if (ok) done++;
        }
        if (job.next >= job.cells.size()) {
            s.roaded().add(job.building);
            jobs.remove(s.id());
            LweServer.get().ifPresent(LweServer::markDirty);
        }
        if (done > 0) LweServer.get().ifPresent(LweServer::markDirty);
        return done;
    }

    // ------------------------------------------------------------------ planejar

    /** Escolhe a próxima construção pronta sem caminho e traça o caminho dela. */
    Optional<Job> plan(ServerLevel level, Settlement s) {
        for (Building b : s.buildings()) {
            if (b.stage() != Building.Stage.DONE || !b.sited() || s.roaded().contains(b.id())) continue;
            Optional<Blueprint> bp = blueprints.apply(b.plan());
            if (bp.isEmpty() || !BuildPlacer.loaded(level, b.x() - MARGIN, b.z() - MARGIN, b.sizeX() + 2 * MARGIN, b.sizeZ() + 2 * MARGIN)) continue;
            Optional<BlockPos[]> door = door(level, b, bp.get());
            if (door.isEmpty()) {   // sem porta (lavoura, poço): não precisa de caminho
                s.roaded().add(b.id());
                continue;
            }
            Route r = route(level, s, door.get()[1], door.get()[0].getY() - 1);
            if (r.unloaded) continue;   // tenta quando a área estiver carregada
            if (r.cells == null) {      // sem caminho possível (penhasco, água): desiste desta
                s.roaded().add(b.id());
                LivingWorld.LOG.debug("Living World: sem caminho para {} em {}", b.plan(), s.name());
                continue;
            }
            BlockPos d = door.get()[0], e = door.get()[1];
            Direction toDoor = Direction.getNearest(d.getX() - e.getX(), 0, d.getZ() - e.getZ());
            return Optional.of(new Job(b.id(), r.cells, r.target, d.getY(), toDoor));
        }
        return Optional.empty();
    }

    /** A porta da construção que já está no mundo: {porta (metade de baixo), coluna logo do lado de fora}. */
    static Optional<BlockPos[]> door(ServerLevel level, Building b, Blueprint bp) {
        BuildPlacer.Placement pl = new BuildPlacer.Placement(bp.size(), b);
        for (Blueprint.Block blk : bp.blocks()) {
            if (!(blk.state().getBlock() instanceof DoorBlock) || blk.state().getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            BlockPos at = pl.world(blk.pos());
            if (!level.isLoaded(at) || !(level.getBlockState(at).getBlock() instanceof DoorBlock)) continue;
            Direction facing = blk.state().rotate(pl.rotation).getValue(DoorBlock.FACING);
            for (Direction dir : new Direction[]{facing, facing.getOpposite()}) {
                BlockPos out = at.relative(dir);
                if (!inside(b, out.getX(), out.getZ())) return Optional.of(new BlockPos[]{at, out});
            }
        }
        return Optional.empty();
    }

    static boolean inside(Building b, int x, int z) {
        return x >= b.x() && z >= b.z() && x < b.x() + b.sizeX() && z < b.z() + b.sizeZ();
    }

    record Route(List<int[]> cells, int[] target, boolean unloaded) {}

    /**
     * Caminho (A*) da coluna de fora da porta até a estrada mais perto ou o centro. Passos de no máximo um bloco
     * de altura; estrada já feita sai mais barata (as casas se ligam umas nas outras).
     */
    Route route(ServerLevel level, Settlement s, BlockPos start, int startFloor) {
        Set<Long> roads = new HashSet<>();
        for (long p : s.roads()) roads.add(column(BlockPos.getX(p), BlockPos.getZ(p)));
        // Destino: a estrada mais perto, se estiver mais perto que o centro; senão, o centro.
        int tx = (int) Math.floor(s.center().x()), tz = (int) Math.floor(s.center().z());
        long best = dist2(start.getX(), start.getZ(), tx, tz);
        for (long p : s.roads()) {
            long d = dist2(start.getX(), start.getZ(), BlockPos.getX(p), BlockPos.getZ(p));
            if (d < best) { best = d; tx = BlockPos.getX(p); tz = BlockPos.getZ(p); }
        }
        int minX = Math.min(start.getX(), tx) - MARGIN, maxX = Math.max(start.getX(), tx) + MARGIN;
        int minZ = Math.min(start.getZ(), tz) - MARGIN, maxZ = Math.max(start.getZ(), tz) + MARGIN;
        Map<Long, Integer> ground = new HashMap<>();
        Map<Long, Double> g = new HashMap<>();
        Map<Long, Long> from = new HashMap<>();
        PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        long s0 = column(start.getX(), start.getZ());
        Integer h0 = height(level, s, start.getX(), start.getZ());
        if (h0 == null) return new Route(null, null, level.getChunkSource().getChunkNow(start.getX() >> 4, start.getZ() >> 4) == null);
        ground.put(s0, h0);
        g.put(s0, 0.0);
        open.add(new double[]{0, start.getX(), start.getZ()});
        boolean unloaded = false;
        int opened = 0;
        long end = Long.MIN_VALUE;
        while (!open.isEmpty() && opened++ < SEARCH_NODES) {
            double[] cur = open.poll();
            int x = (int) cur[1], z = (int) cur[2];
            long key = column(x, z);
            if ((x == tx && z == tz) || (key != s0 && roads.contains(key))) { end = key; break; }
            int hy = ground.get(key);
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                int nx = x + dir.getStepX(), nz = z + dir.getStepZ();
                if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) continue;
                long nk = column(nx, nz);
                Integer ny = ground.get(nk);
                if (ny == null && !ground.containsKey(nk)) {
                    if (level.getChunkSource().getChunkNow(nx >> 4, nz >> 4) == null) { unloaded = true; continue; }
                    ny = height(level, s, nx, nz);
                    ground.put(nk, ny);
                }
                if (ny == null || Math.abs(ny - hy) > 1) continue;
                double step = 1 + 2 * Math.abs(ny - hy) + (roads.contains(nk) ? -0.6 : 0);
                double ng = g.get(key) + step;
                if (ng >= g.getOrDefault(nk, Double.MAX_VALUE)) continue;
                g.put(nk, ng);
                from.put(nk, key);
                open.add(new double[]{ng + Math.abs(nx - tx) + Math.abs(nz - tz), nx, nz});
            }
        }
        if (end == Long.MIN_VALUE) return new Route(null, null, unloaded);
        List<int[]> cells = new ArrayList<>();
        for (long k = end; ; k = from.get(k)) {
            cells.add(0, new int[]{colX(k), colZ(k)});
            if (k == s0) break;
        }
        // A última coluna já é estrada (ou o centro): o caminho para nela.
        int n = cells.size();
        int[] gnd = new int[n], t = new int[n];
        for (int i = 0; i < n; i++) gnd[i] = ground.get(column(cells.get(i)[0], cells.get(i)[1]));
        t = profile(gnd, startFloor);
        if (t == null) return new Route(null, null, false);
        return new Route(cells, t, false);
    }

    /**
     * Altura final de cada coluna: começa logo abaixo do piso da porta (se der), sobe ou desce no máximo um por
     * passo, sem degrau isolado, e termina na altura do chão (encosta na estrada que já existe). Nulo se precisar
     * cortar ou aterrar mais que {@link #MAX_CUT_FILL}.
     */
    static int[] profile(int[] ground, int doorGround) {
        int n = ground.length;
        int[] t = ground.clone();
        if (Math.abs(doorGround - ground[0]) <= MAX_CUT_FILL) t[0] = doorGround;
        for (int i = 1; i < n; i++) t[i] = Math.max(t[i - 1] - 1, Math.min(t[i - 1] + 1, t[i]));
        t[n - 1] = ground[n - 1];
        for (int i = n - 2; i >= 1; i--) t[i] = Math.max(t[i + 1] - 1, Math.min(t[i + 1] + 1, t[i]));
        // Degrau isolado (sobe e desce logo): aplaina.
        for (int i = 1; i < n - 1; i++) if (t[i - 1] == t[i + 1] && t[i] != t[i - 1]) t[i] = t[i - 1];
        for (int i = 0; i < n; i++) {
            if (Math.abs(t[i] - ground[i]) > MAX_CUT_FILL) return null;
            if (i > 0 && Math.abs(t[i] - t[i - 1]) > 1) return null;
        }
        return t;
    }

    /** Altura do chão (último bloco sólido) se a coluna serve de estrada; nulo se não serve ou não está carregada. */
    static Integer height(ServerLevel level, Settlement s, int x, int z) {
        LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c == null) return null;
        for (Building b : s.buildings()) if (b.sited() && inside(b, x, z)) return null;
        int y = BuildPlacer.surface(c, x, z) - 1;
        BlockState st = c.getBlockState(new BlockPos(x, y, z));
        if (st.is(Blocks.DIRT_PATH) || st.getBlock() instanceof StairBlock && s.roads().contains(new BlockPos(x, y - 1, z).asLong()))
            return st.is(Blocks.DIRT_PATH) ? y : y - 1;
        if (!BuildPlacer.natural(st) || st.isAir() || !st.getFluidState().isEmpty()) return null;
        // Duas alturas livres em cima (ninguém anda por baixo de tronco).
        for (int k = 1; k <= 2; k++) {
            BlockState up = c.getBlockState(new BlockPos(x, y + k, z));
            if (!Terrain.open(up) && !(BuildPlacer.natural(up) && !BuildPlacer.tree(up) && k == 1)) return null;
        }
        return y;
    }

    // ------------------------------------------------------------------ fazer

    /** Faz uma coluna da estrada. Verdadeiro se mexeu; falso se não precisou; nulo se tem de esperar. */
    Boolean placeCell(ServerLevel level, Settlement s, Job job, int i, long now) {
        int x = job.cells.get(i)[0], z = job.cells.get(i)[1], t = job.target[i];
        LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c == null) return null;
        if (!level.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class,
                new net.minecraft.world.phys.AABB(x - 0.5, t - 1, z - 0.5, x + 1.5, t + 3, z + 1.5)).isEmpty()) return null;
        boolean changed = false;
        int y = BuildPlacer.surface(c, x, z) - 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // Cortar o que passa da altura.
        for (int k = y; k > t; k--) {
            BlockState st = c.getBlockState(p.set(x, k, z));
            if (!BuildPlacer.natural(st) || BuildPlacer.tree(st)) return false;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            changed = true;
        }
        // Aterrar até a altura.
        for (int k = y + 1; k <= t; k++) {
            BlockState st = c.getBlockState(p.set(x, k, z));
            if (!Terrain.open(st)) return false;
            level.setBlock(p, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            changed = true;
        }
        // Tirar mato e neve de cima.
        for (int k = t + 1; k <= t + 2; k++) {
            BlockState st = c.getBlockState(p.set(x, k, z));
            if (!st.isAir() && Terrain.open(st) && BuildPlacer.natural(st)) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                changed = true;
            }
        }
        // A pá: terra e grama viram caminho de terra.
        BlockState top = c.getBlockState(p.set(x, t, z));
        if (top.is(BlockTags.DIRT) && !top.is(Blocks.DIRT_PATH) && !top.is(Blocks.MUD) && !top.is(Blocks.ROOTED_DIRT)) {
            level.setBlock(p, Blocks.DIRT_PATH.defaultBlockState(), Block.UPDATE_ALL);
            changed = true;
        }
        s.roads().add(new BlockPos(x, t, z).asLong());
        // Escada: onde a próxima coluna é um degrau acima, ou a porta fica um degrau acima da primeira coluna.
        Direction up = null;
        if (i + 1 < job.cells.size() && job.target[i + 1] == t + 1)
            up = Direction.getNearest(job.cells.get(i + 1)[0] - x, 0, job.cells.get(i + 1)[1] - z);
        else if (i > 0 && job.target[i - 1] == t + 1)
            up = Direction.getNearest(job.cells.get(i - 1)[0] - x, 0, job.cells.get(i - 1)[1] - z);
        else if (i == 0 && job.doorFloor == t + 2)
            up = job.toDoor;
        if (up != null && stair(level, s, p.set(x, t + 1, z), up, now)) changed = true;
        return changed;
    }

    /** Põe um degrau de pedra virado para {@code up} (por onde se sobe), pagando com pedregulho do estoque. */
    boolean stair(ServerLevel level, Settlement s, BlockPos at, Direction up, long now) {
        BlockState here = level.getBlockState(at);
        if (here.getBlock() instanceof StairBlock) return false;
        if (!Terrain.open(here) || !Terrain.open(level.getBlockState(at.above()))) return false;
        Key stairs = new Key("minecraft", "cobblestone_stairs"), cobble = new Key("minecraft", "cobblestone");
        if (sim.stockOut(s, stairs, 1, StockReason.BUILT, now) == 0 && sim.stockOut(s, cobble, 1, StockReason.BUILT, now) == 0) return false;
        level.setBlock(at, Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up), Block.UPDATE_ALL);
        return true;
    }

    // ------------------------------------------------------------------ colunas

    static long column(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }
    static int colX(long k) { return (int) (k >> 32); }
    static int colZ(long k) { return (int) k; }
    static long dist2(int ax, int az, int bx, int bz) { long dx = ax - bx, dz = az - bz; return dx * dx + dz * dz; }
}
