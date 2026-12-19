package dev.aetherfall.lwe.build.wall;

import dev.aetherfall.lwe.build.BuildPlacer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Comando de administrador para ver o desenho: monta na hora uma muralha de amostra em volta de um ponto (tira as
 * árvores e o mato da área antes). Só para fotos e testes; a vila de verdade constrói bloco por bloco.
 */
public final class WallPreview {
    private WallPreview() {}

    /** Chão firme na coluna, sem contar árvore, folha nem mato. */
    public static int ground(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (y > level.getMinBuildHeight()) {
            BlockState st = level.getBlockState(p.set(x, y, z));
            if (!st.isAir() && !BuildPlacer.tree(st) && !st.canBeReplaced() && st.getFluidState().isEmpty()) return y;
            if (!st.getFluidState().isEmpty()) return y;
            y--;
        }
        return y;
    }

    /** Monta a amostra num quadrado de lado {@code 2·half+1} centrado em {@code at}; devolve o desenho. */
    public static WallDesign.Plan build(ServerLevel level, BlockPos at, WallDesign.Style style, int half, Direction gateSide) {
        int x0 = at.getX() - half, z0 = at.getZ() - half, x1 = at.getX() + half, z1 = at.getZ() + half;
        // Limpa árvores e mato (só na amostra).
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0 - 6; x <= x1 + 6; x++) for (int z = z0 - 6; z <= z1 + 6; z++) {
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 2;
            int g = ground(level, x, z);
            for (int y = top; y > g; y--) {
                BlockState st = level.getBlockState(p.set(x, y, z));
                if (!st.isAir() && (BuildPlacer.tree(st) || st.canBeReplaced())) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        WallDesign.Plan plan = WallDesign.design(style, x0, z0, x1, z1, gateSide, (x, z) -> ground(level, x, z), at.asLong());
        for (WallDesign.Piece piece : plan.pieces()) level.setBlock(piece.pos(), piece.state(), Block.UPDATE_CLIENTS);
        return plan;
    }

    /**
     * Monta na hora a muralha torta em volta das construções de uma vila (amostra para fotos). Tira árvores e mato só
     * perto da linha do muro.
     */
    public static WallDesign.Plan buildAround(ServerLevel level, dev.aetherfall.lwe.sim.settlement.Settlement s, WallDesign.Style style,
                                              double towardX, double towardZ) {
        java.util.List<dev.aetherfall.lwe.sim.build.WallOutline.Rect> rects = new java.util.ArrayList<>();
        for (var b : s.buildings()) if (b.sited()) rects.add(new dev.aetherfall.lwe.sim.build.WallOutline.Rect(b.x(), b.z(), b.sizeX(), b.sizeZ()));
        int cx = (int) Math.floor(s.center().x()), cz = (int) Math.floor(s.center().z());
        // A praça só entra se estiver perto das casas; senão o centro do muro é o meio das construções (Trigal: as casas
        // ficaram 40 blocos ao sul do ponto de fundação e o muro fazia um "rabo" para ir buscar a praça).
        if (!rects.isEmpty()) {
            double near = Double.MAX_VALUE, mx = 0, mz = 0;
            for (var r : rects) {
                near = Math.min(near, Math.hypot(r.x() + r.w() / 2.0 - cx, r.z() + r.d() / 2.0 - cz));
                mx += r.x() + r.w() / 2.0; mz += r.z() + r.d() / 2.0;
            }
            if (near > 20) { cx = (int) Math.round(mx / rects.size()); cz = (int) Math.round(mz / rects.size()); }
        }
        // Amostra anterior desta vila: some antes da nova (só no comando de teste).
        java.util.List<BlockPos> old = LAST.remove(s.id());
        if (old != null) for (BlockPos q : old) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        // Espaço para o que a vila ainda vai construir (casas, plantação, cercado...), conforme o rumo do líder.
        java.util.List<dev.aetherfall.lwe.sim.build.WallOutline.Rect> future = java.util.List.of();
        var simOpt = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim);
        if (simOpt.isPresent()) {
            var sim = simOpt.get();
            var species = sim.dominantSpecies(s);
            if (species.isPresent()) {
                int alive = (int) s.residentList().stream().filter(id -> sim.personas().get(id).filter(dev.aetherfall.lwe.sim.persona.Persona::alive).isPresent()).count();
                var agenda = sim.leaders().leaderOf(s).isPresent() ? java.util.Optional.of(sim.leaders().agendaOf(s)) : java.util.Optional.<dev.aetherfall.lwe.sim.leader.Agenda>empty();
                var sizes = dev.aetherfall.lwe.sim.build.SettlementPlanner.futureSizes(s, sim.blueprints(), alive, species.get(), agenda,
                        new java.util.SplittableRandom(s.id().getLeastSignificantBits()));
                future = dev.aetherfall.lwe.sim.build.WallOutline.futureLots(rects, cx, cz, sizes, 3);
                LAST_FUTURE.put(s.id(), future);
            }
        }
        java.util.List<dev.aetherfall.lwe.sim.build.WallOutline.Rect> all = new java.util.ArrayList<>(rects);
        all.addAll(future);
        // Folga larga (8) e forma redonda (fecha vãos de até 24): espaço de dentro para crescer, sem muro estreito.
        var outline = dev.aetherfall.lwe.sim.build.WallOutline.of(all, cx, cz, 8, 8, 12);
        // O muro nunca passa por cima de construção que já existia no mundo (de jogador, de outro mod, ruína): o que ele
        // encosta vira mais uma construção a cercar, e o contorno é refeito (teste em Trigal, 2026-12-16: passou por
        // cima da torre de pedra que já estava no mapa).
        java.util.Set<Long> known = new java.util.HashSet<>();
        for (int round = 0; round < 4; round++) {
            java.util.List<dev.aetherfall.lwe.sim.build.WallOutline.Rect> hit = obstacles(level, outline.loop(), known);
            if (hit.isEmpty()) break;
            all.addAll(hit);
            outline = dev.aetherfall.lwe.sim.build.WallOutline.of(all, cx, cz, 8, 8, 12);
        }
        final var fo = outline;
        rects = new java.util.ArrayList<>(all); // escada e passarela também desviam deles
        final var rectsF = rects;
        java.util.function.BiPredicate<Integer, Integer> free = (x, z) -> {
            for (var r : rectsF) if (x >= r.x() - 1 && x <= r.x() + r.w() && z >= r.z() - 1 && z <= r.z() + r.d()) return false;
            return true;
        };
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (int[] c : fo.loop()) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            int x = c[0] + dx, z = c[1] + dz;
            if (!done.add(BlockPos.asLong(x, 0, z))) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 2;
            int g = ground(level, x, z);
            for (int y = top; y > g; y--) {
                BlockState st = level.getBlockState(p.set(x, y, z));
                if (!st.isAir() && (BuildPlacer.tree(st) || st.canBeReplaced()) && st.getFluidState().isEmpty())
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        WallDesign.Plan plan = WallDesign.designLoop(style, fo.loop(), fo::isInside, towardX, towardZ, free,
                (x, z) -> ground(level, x, z), s.id().getMostSignificantBits());
        java.util.List<BlockPos> placed = new java.util.ArrayList<>();
        for (WallDesign.Piece piece : plan.pieces()) {
            level.setBlock(piece.pos(), piece.state(), Block.UPDATE_CLIENTS);
            if (piece.role() != WallDesign.Role.PATH) placed.add(piece.pos());
        }
        LAST.put(s.id(), placed);
        return plan;
    }

    private static final java.util.Map<java.util.UUID, java.util.List<BlockPos>> LAST = new java.util.HashMap<>();
    /** Lotes futuros da última amostra (para o comando contar). */
    public static final java.util.Map<java.util.UUID, java.util.List<dev.aetherfall.lwe.sim.build.WallOutline.Rect>> LAST_FUTURE = new java.util.HashMap<>();

    /**
     * Bloco feito por alguém: tábua, cerca, porta, cama, vidro, lã, tijolo, pedra lavrada, baú e o que tem bloco de
     * dados. Pedra do morro (calcita, rochedos do Terralith de laje e escada de pedra bruta) não conta: na primeira
     * versão ela contava e o muro de Trigal fez uma volta enorme para "cercar" o morro (2026-12-16).
     */
    public static boolean built(BlockState st) {
        if (st.isAir() || !st.getFluidState().isEmpty() || BuildPlacer.tree(st)) return false;
        if (st.hasBlockEntity()) return true;
        var b = st.getBlock();
        if (b instanceof net.minecraft.world.level.block.CropBlock || b instanceof net.minecraft.world.level.block.FarmBlock
                || b instanceof net.minecraft.world.level.block.TorchBlock || b instanceof net.minecraft.world.level.block.LanternBlock) return true;
        String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
        boolean crafted = path.contains("brick") || path.contains("polished") || path.contains("planks") || path.contains("tile")
                || path.contains("smooth") || path.contains("chiseled") || path.contains("cut_");
        if (st.is(net.minecraft.tags.BlockTags.SLABS) || st.is(net.minecraft.tags.BlockTags.STAIRS) || st.is(net.minecraft.tags.BlockTags.WALLS))
            return crafted || st.is(net.minecraft.tags.BlockTags.WOODEN_SLABS) || st.is(net.minecraft.tags.BlockTags.WOODEN_STAIRS);
        return crafted || st.is(net.minecraft.tags.BlockTags.PLANKS) || st.is(net.minecraft.tags.BlockTags.FENCES)
                || st.is(net.minecraft.tags.BlockTags.FENCE_GATES) || st.is(net.minecraft.tags.BlockTags.DOORS)
                || st.is(net.minecraft.tags.BlockTags.TRAPDOORS) || st.is(net.minecraft.tags.BlockTags.BEDS)
                || st.is(net.minecraft.tags.BlockTags.WOOL) || st.is(net.minecraft.tags.BlockTags.WOOL_CARPETS)
                || st.is(net.minecraft.tags.BlockTags.RAILS) || st.is(net.minecraft.tags.BlockTags.BANNERS)
                || st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || st.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES)
                || (st.is(net.minecraft.tags.BlockTags.LOGS) && st.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)
                    && st.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) != net.minecraft.core.Direction.Axis.Y);
    }

    /**
     * Construções do mundo que a linha do muro (com 3 blocos de folga para a passarela e as torres) encosta: o retângulo
     * em volta de cada grupo de blocos de construção, achado a partir do bloco encostado (até 48 de lado).
     */
    static java.util.List<dev.aetherfall.lwe.sim.build.WallOutline.Rect> obstacles(ServerLevel level, java.util.List<int[]> loop, java.util.Set<Long> known) {
        java.util.List<dev.aetherfall.lwe.sim.build.WallOutline.Rect> out = new java.util.ArrayList<>();
        java.util.Set<Long> checked = new java.util.HashSet<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int[] c : loop) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int x = c[0] + dx, z = c[1] + dz;
            long k = BlockPos.asLong(x, 0, z);
            if (!checked.add(k) || known.contains(k)) continue;
            if (!level.hasChunk(x >> 4, z >> 4) || !builtColumn(level, p, x, z)) continue;
            // Junta o grupo (colunas vizinhas com bloco de construção).
            int minX = x, maxX = x, minZ = z, maxZ = z;
            java.util.ArrayDeque<long[]> q = new java.util.ArrayDeque<>();
            q.add(new long[] {x, z});
            known.add(k);
            while (!q.isEmpty()) {
                long[] cur = q.poll();
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = (int) cur[0] + d[0], nz = (int) cur[1] + d[1];
                    long nk = BlockPos.asLong(nx, 0, nz);
                    if (known.contains(nk) || Math.abs(nx - x) > 48 || Math.abs(nz - z) > 48) continue;
                    if (!level.hasChunk(nx >> 4, nz >> 4) || !builtColumn(level, p, nx, nz)) continue;
                    known.add(nk);
                    minX = Math.min(minX, nx); maxX = Math.max(maxX, nx); minZ = Math.min(minZ, nz); maxZ = Math.max(maxZ, nz);
                    q.add(new long[] {nx, nz});
                }
            }
            out.add(new dev.aetherfall.lwe.sim.build.WallOutline.Rect(minX, minZ, maxX - minX + 1, maxZ - minZ + 1));
        }
        return out;
    }

    /** A coluna tem bloco de construção perto do chão (até 10 acima)? */
    private static boolean builtColumn(ServerLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        int g = ground(level, x, z);
        for (int y = g - 1; y <= g + 10; y++) if (built(level.getBlockState(p.set(x, y, z)))) return true;
        return false;
    }
}
