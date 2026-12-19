package dev.aetherfall.lwe.combat.raid;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * O "mapa" de uma masmorra: todos os lugares onde se pisa, ligados a partir da superfície (como um jogador descendo as
 * escadas). O caminho do jogo só enxerga uns 30 blocos; uma masmorra do Dungeon Crawl desce 60 ou mais, por escadas
 * em espiral. Com o mapa o grupo desce de trecho em trecho (pontos a cada {@link #STEP} passos) e sobe de volta pelo
 * mesmo caminho. Só lê blocos de pedaços já carregados (nunca força carregamento).
 */
final class DungeonRoute {
    /** Folga ao redor da caixa da masmorra (a escada de entrada pode ficar fora dela). */
    static final int MARGIN = 20;
    static final int MAX_CELLS = 500_000;
    static final int STEP = 3;
    private static final long NONE = Long.MIN_VALUE;
    /** Todos os passos do último caminho pedido (down/up/between), antes de pular pontos. */
    static List<BlockPos> lastFull = List.of();

    private final Long2LongOpenHashMap parent = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap dist = new Long2LongOpenHashMap();

    private DungeonRoute() {
        parent.defaultReturnValue(NONE);
        dist.defaultReturnValue(-1);
    }

    /** O lugar mais alto do mapa. */
    @Nullable
    BlockPos highest() {
        BlockPos best = null;
        for (long k : parent.keySet()) {
            BlockPos p = BlockPos.of(k);
            if (best == null || p.getY() > best.getY()) best = p;
        }
        return best;
    }

    java.util.Set<Long> cells() {
        return parent.keySet();
    }

    int size() {
        return parent.size();
    }

    static DungeonRoute build(ServerLevel level, BoundingBox box) {
        return build(level, box, null);
    }

    /** {@code inner}: em vez da superfície, começa destes lugares (para ver até onde se sobe de dentro). */
    static DungeonRoute build(ServerLevel level, BoundingBox box, @Nullable List<BlockPos> inner) {
        DungeonRoute r = new DungeonRoute();
        int minX = box.minX() - MARGIN, maxX = box.maxX() + MARGIN, minZ = box.minZ() - MARGIN, maxZ = box.maxZ() + MARGIN;
        int minY = Math.max(level.getMinBuildHeight() + 1, box.minY() - 2);
        int top = box.maxY();
        LongArrayFIFOQueue q = new LongArrayFIFOQueue();
        // Sementes: o chão de fora (superfície) em volta e em cima da masmorra.
        for (int x = minX; x <= maxX; x++)
            for (int z = minZ; z <= maxZ; z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                top = Math.max(top, y + 2);
                BlockPos p = new BlockPos(x, y, z);
                if (inner == null && y >= minY && stand(level, p)) {
                    long k = p.asLong();
                    r.parent.put(k, k);
                    r.dist.put(k, 0);
                    q.enqueue(k);
                }
            }
        if (inner != null)
            for (BlockPos p : inner) {
                long k = p.asLong();
                if (r.parent.containsKey(k)) continue;
                r.parent.put(k, k);
                r.dist.put(k, 0);
                q.enqueue(k);
            }
        r.expand(level, q, minX, maxX, minY, top, minZ, maxZ);
        if (breakNext) {
            // Segunda volta: só agora as grades contam como passagem, partindo de tudo que já se alcança sem quebrar
            // nada. Assim o caminho usa a porta de verdade e só quebra grade onde não tem outro jeito (antes ele
            // escolhia entrar pela janela gradeada da torre, que é mais curto, e ficava preso embaixo dela).
            breakNext = false;
            bars = true;
            try {
                for (long k : r.parent.keySet().toLongArray()) q.enqueue(k);
                r.expand(level, q, minX, maxX, minY, top, minZ, maxZ);
            } finally {
                bars = false;
            }
        }
        return r;
    }

    private void expand(ServerLevel level, LongArrayFIFOQueue q, int minX, int maxX, int minY, int top, int minZ, int maxZ) {
        DungeonRoute r = this;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        while (!q.isEmpty() && r.parent.size() < MAX_CELLS) {
            long k = q.dequeueLong();
            BlockPos c = BlockPos.of(k);
            long d = r.dist.get(k);
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int dy = 1; dy >= -3; dy--) {
                    int nx = c.getX() + dir.getStepX(), ny = c.getY() + dy, nz = c.getZ() + dir.getStepZ();
                    if (nx < minX || nx > maxX || nz < minZ || nz > maxZ || ny < minY || ny > top) continue;
                    if (!level.hasChunk(nx >> 4, nz >> 4)) continue;
                    m.set(nx, ny, nz);
                    long nk = m.asLong();
                    if (r.parent.containsKey(nk)) {
                        if (dy <= 0) break; // achou o chão desse lado
                        continue;
                    }
                    if (!stand(level, m)) {
                        if (dy <= 0 && wall(level, m)) break; // parede: não desce por dentro dela
                        continue;
                    }
                    if (dy == 1 && ceiling(level, c) - ny < 0.9) continue; // sem espaço para subir o degrau
                    if (dy < 0) { // queda: a coluna do lado tem que estar livre até a altura de quem está em cima
                        if (columnCeiling(level, nx, nz, ny, c.getY() + 2) < c.getY() + 1.3) continue;
                    }
                    r.parent.put(nk, k);
                    r.dist.put(nk, d + 1);
                    q.enqueue(nk);
                    break;
                }
            }
        }
    }

    /**
     * Dá para ficar em pé aqui: chão firme embaixo, sem lava, e 1,8 de altura livre medida como o jogo mede (meio
     * bloco conta: a escada em espiral do Dungeon Crawl tem degrau virado em cima da cabeça, que só ocupa a metade
     * de cima do bloco).
     */
    static boolean stand(ServerLevel level, BlockPos p) {
        BlockState below = level.getBlockState(p.below());
        if (below.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || below.is(BlockTags.FIRE)) return false;
        // Nadando na superfície (água nos pés, ar na cabeça), como o jogador atravessa um lago; com a cabeça
        // embaixo d'água, não (se afogavam no lago ao lado da torre).
        if (!level.getFluidState(p.above()).isEmpty()) return false;
        // Boiando: ar aqui, água logo embaixo (o corpo fica com os pés na água). Daqui se sobe um bloco para fora.
        if (below.getFluidState().is(FluidTags.WATER) && level.getFluidState(p).isEmpty())
            return solid(level, p, level.getBlockState(p)).isEmpty() && ceiling(level, p) - p.getY() >= 1.5;
        // Com água nos pés só se tem chão embaixo (andando no raso); sem chão é afundar (vira o lugar "boiando" de cima).
        if (level.getFluidState(p).is(FluidTags.WATER) && below.getCollisionShape(level, p.below()).isEmpty()) return false;
        double f = floor(level, p.below(), below);
        if (Double.isNaN(f)) return false;
        return ceiling(level, p) - (p.getY() + f) >= 1.8;
    }

    /** Altura do chão em relação ao bloco de cima (0 bloco inteiro, -0,5 laje de baixo ou degrau), NaN se não serve. */
    static double floor(ServerLevel level, BlockPos pos, BlockState s) {
        var shape = s.getCollisionShape(level, pos);
        if (shape.isEmpty()) return Double.NaN;
        double top = shape.max(net.minecraft.core.Direction.Axis.Y);
        if (top > 1.0) return Double.NaN; // cerca e muro: não se sobe
        if (s.getBlock() instanceof net.minecraft.world.level.block.StairBlock
                && s.getValue(net.minecraft.world.level.block.StairBlock.HALF) == net.minecraft.world.level.block.state.properties.Half.BOTTOM)
            return -0.5; // pisa na parte baixa do degrau
        return top - 1.0;
    }

    /**
     * Onde o bloco começa por baixo. Degrau virado (escada de cabeça para baixo) conta como meia altura: a perninha
     * dele fica só de um lado, e a escada em espiral é feita para passar pelo outro.
     */
    static double low(BlockState s, net.minecraft.world.phys.shapes.VoxelShape shape) {
        if (s.getBlock() instanceof net.minecraft.world.level.block.StairBlock
                && s.getValue(net.minecraft.world.level.block.StairBlock.HALF) == net.minecraft.world.level.block.state.properties.Half.TOP)
            return 0.5;
        return shape.min(net.minecraft.core.Direction.Axis.Y);
    }

    /** Grade de ferro: o aventureiro quebra no caminho, como um jogador com picareta (a masmorra fecha salas com elas). */
    static boolean breakable(BlockState s) {
        return bars && s.is(net.minecraft.world.level.block.Blocks.IRON_BARS);
    }

    /** Montando o mapa "quebrando grades" (só quando sem quebrar não se chega). Servidor tem uma linha só. */
    private static boolean bars;

    /** O mapa com as grades de ferro contando como passagem (o grupo quebra elas no caminho). */
    static DungeonRoute buildBreaking(ServerLevel level, BoundingBox box) {
        breakNext = true;
        return build(level, box, null);
    }

    /**
     * O mapa a partir de onde o grupo está (não de qualquer chão de fora: o telhado da torre também é "chão" visto de
     * cima, e o caminho começava lá em cima, onde ninguém sobe). A caixa cresce para incluir o grupo.
     */
    static DungeonRoute fromHere(ServerLevel level, BoundingBox box, BlockPos here, boolean breaking) {
        BlockPos start = null;
        for (int dy = 1; dy >= -4 && start == null; dy--) {
            BlockPos p = here.above(dy);
            if (stand(level, p)) start = p;
        }
        if (start == null) start = here;
        BoundingBox wide = new BoundingBox(Math.min(box.minX(), start.getX() - 4 + MARGIN), Math.min(box.minY(), start.getY() - 4),
                Math.min(box.minZ(), start.getZ() - 4 + MARGIN), Math.max(box.maxX(), start.getX() + 4 - MARGIN),
                Math.max(box.maxY(), start.getY() + 4), Math.max(box.maxZ(), start.getZ() + 4 - MARGIN));
        breakNext = breaking;
        return build(level, wide, List.of(start));
    }

    private static boolean breakNext;

    /** Grade de ferro de verdade (para quebrar no caminho), mesmo fora da montagem do mapa. */
    static boolean isBars(BlockState s) {
        return s.is(net.minecraft.world.level.block.Blocks.IRON_BARS);
    }

    static net.minecraft.world.phys.shapes.VoxelShape solid(ServerLevel level, BlockPos p, BlockState s) {
        return breakable(s) ? net.minecraft.world.phys.shapes.Shapes.empty() : s.getCollisionShape(level, p);
    }

    /** Bloco que ocupa a parte de baixo (parede ou chão de verdade, não um degrau virado lá em cima). */
    static boolean wall(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.FENCE_GATES)) return false;
        var shape = solid(level, p, s);
        return !shape.isEmpty() && low(s, shape) < 0.5;
    }

    /** O primeiro bloco que bate na cabeça na coluna (x, z), de {@code fromY + 2} até {@code toY}. */
    static double columnCeiling(ServerLevel level, int x, int z, int fromY, int toY) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = fromY; y <= toY; y++) {
            q.set(x, y, z);
            BlockState s = level.getBlockState(q);
            if (y < fromY + 1) continue; // os pés e a cabeça já foram vistos em stand()
            if (s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.FENCE_GATES)) continue;
            var shape = solid(level, q, s);
            if (!shape.isEmpty()) return y + low(s, shape);
        }
        return toY + 1;
    }

    /** Onde começa o primeiro bloco que bate na cabeça, olhando de {@code p} até 3 para cima. */
    static double ceiling(ServerLevel level, BlockPos p) {
        for (int i = 0; i < 3; i++) {
            BlockPos q = p.above(i);
            BlockState s = level.getBlockState(q);
            if (s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE)) return q.getY();
            if (s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.FENCE_GATES)) continue;
            var shape = solid(level, q, s);
            if (!shape.isEmpty()) return q.getY() + low(s, shape);
        }
        return p.getY() + 3;
    }

    static boolean passable(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE)) return false;
        if (s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.FENCE_GATES)) return true;
        return solid(level, p, s).isEmpty();
    }

    /** O lugar alcançável mais perto de {@code target} (até 3 blocos), ou nulo. */
    @Nullable
    BlockPos nearestCell(BlockPos target) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-3, -3, -3), target.offset(3, 2, 3)))
            if (parent.containsKey(p.asLong())) {
                double d = p.distSqr(target);
                if (d < bd) {
                    bd = d;
                    best = p.immutable();
                }
            }
        return best;
    }

    /** Passos desde a superfície até o lugar, ou -1 se não dá para chegar. */
    long steps(BlockPos cell) {
        return dist.get(cell.asLong());
    }

    /** Caminho da superfície até o lugar (pontos a cada {@link #STEP} passos, e os pontos onde muda de andar). */
    @Nullable
    List<BlockPos> down(BlockPos cell) {
        List<BlockPos> chain = chain(cell);
        if (chain == null) return null;
        Collections.reverse(chain);
        return thin(chain);
    }

    /** Caminho do lugar até a superfície. */
    @Nullable
    List<BlockPos> up(BlockPos cell) {
        List<BlockPos> chain = chain(cell);
        return chain == null ? null : thin(chain);
    }

    /** Todos os passos do lugar até a superfície (sem pular nenhum). */
    @Nullable
    List<BlockPos> rawUp(BlockPos cell) {
        return chain(cell);
    }

    /** Caminho de um lugar a outro lá dentro: sobe até onde os dois caminhos se encontram e desce de novo. */
    @Nullable
    List<BlockPos> between(BlockPos from, BlockPos to) {
        List<BlockPos> a = chain(from), b = chain(to);
        if (b == null) return null;
        if (a == null) return down(to);
        java.util.Map<BlockPos, Integer> inB = new java.util.HashMap<>();
        for (int i = 0; i < b.size(); i++) inB.put(b.get(i), i);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : a) {
            Integer j = inB.get(p);
            if (j != null) {
                for (int k = j; k >= 0; k--) out.add(b.get(k));
                return thin(out);
            }
            out.add(p);
        }
        // Sementes diferentes (duas entradas): sobe até a superfície e desce pela outra.
        List<BlockPos> rb = new ArrayList<>(b);
        Collections.reverse(rb);
        out.addAll(rb);
        return thin(out);
    }

    @Nullable
    private List<BlockPos> chain(BlockPos cell) {
        long k = cell.asLong();
        if (!parent.containsKey(k)) return null;
        List<BlockPos> out = new ArrayList<>();
        while (true) {
            out.add(BlockPos.of(k));
            long p = parent.get(k);
            if (p == k || p == NONE || out.size() > MAX_CELLS) break;
            k = p;
        }
        return out;
    }

    /** Fica com um ponto a cada STEP passos, mais os da escada (onde a altura muda), mais o último. */
    static List<BlockPos> thin(List<BlockPos> chain) {
        lastFull = List.copyOf(chain);
        List<BlockPos> out = new ArrayList<>();
        int since = 0;
        for (int i = 0; i < chain.size(); i++) {
            BlockPos p = chain.get(i);
            boolean last = i == chain.size() - 1;
            boolean turn = i > 0 && i < chain.size() - 1 && chain.get(i - 1).getY() != chain.get(i + 1).getY() && since >= 2;
            if (i == 0 || last || ++since >= STEP || turn) {
                out.add(p);
                since = 0;
            }
        }
        return out;
    }
}
