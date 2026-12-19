package dev.aetherfall.lwe.goblin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A porta da casa do jogador e o chão de dentro, achados olhando os blocos em volta da cama (só em chunk já carregado,
 * uma vez por festa; nunca carrega chunk). Só porta de madeira (a que um Goblin consegue abrir com a mão).
 */
public record HouseDoor(BlockPos door, BlockPos outside, BlockPos inside, List<BlockPos> floor) {
    /** Até onde procurar a porta em volta da cama. */
    static final int SEARCH = 10;
    /** Casas pequenas: no máximo tantos blocos de chão. */
    static final int MAX_FLOOR = 220;

    /** Acha a porta mais perto da cama; nulo se não houver porta de madeira ou se a área não estiver carregada. */
    @Nullable
    public static HouseDoor find(ServerLevel level, BlockPos anchor) {
        if (!loaded(level, anchor, SEARCH + 2)) return null;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -SEARCH; dx <= SEARCH; dx++)
            for (int dz = -SEARCH; dz <= SEARCH; dz++)
                for (int dy = -3; dy <= 3; dy++) {
                    m.set(anchor.getX() + dx, anchor.getY() + dy, anchor.getZ() + dz);
                    BlockState st = level.getBlockState(m);
                    if (!(st.getBlock() instanceof DoorBlock) || !st.is(BlockTags.MOB_INTERACTABLE_DOORS)) continue;
                    if (st.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
                    double d = m.distSqr(anchor);
                    if (d < bestD) { bestD = d; best = m.immutable(); }
                }
        if (best == null) return null;
        Direction f = level.getBlockState(best).getValue(DoorBlock.FACING);
        BlockPos a = best.relative(f), b = best.relative(f.getOpposite());
        List<BlockPos> fa = flood(level, a, best, anchor), fb = flood(level, b, best, anchor);
        // Dentro: o lado fechado (menos chão alcançável) que chega perto da cama.
        boolean aInside = closerTo(fa, anchor) < closerTo(fb, anchor) || fa.size() < fb.size() && closerTo(fa, anchor) <= closerTo(fb, anchor);
        BlockPos in = aInside ? a : b, out = aInside ? b : a;
        List<BlockPos> floor = aInside ? fa : fb;
        if (floor.size() >= MAX_FLOOR) {
            // Não é fechado (casa sem parede de um lado): fica só o chão perto da cama.
            floor = floor.stream().filter(p -> p.distSqr(anchor) <= 36).toList();
        }
        if (floor.isEmpty()) floor = List.of(in);
        return new HouseDoor(best, out, in, List.copyOf(floor));
    }

    private static double closerTo(List<BlockPos> cells, BlockPos anchor) {
        double best = Double.MAX_VALUE;
        for (BlockPos p : cells) best = Math.min(best, p.distSqr(anchor));
        return best;
    }

    /** Chão andável ligado a {@code start} sem passar por porta, a até 12 blocos da cama. */
    static List<BlockPos> flood(ServerLevel level, BlockPos start, BlockPos door, BlockPos anchor) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos s = standable(level, start);
        if (s == null) return out;
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(s);
        seen.add(s);
        while (!q.isEmpty() && out.size() < MAX_FLOOR) {
            BlockPos p = q.poll();
            out.add(p);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = standable(level, p.relative(d));
                if (n == null || !seen.add(n)) continue;
                if (n.distSqr(anchor) > 144 || Math.abs(n.getY() - p.getY()) > 1) continue;
                if (level.getBlockState(n).getBlock() instanceof DoorBlock || n.equals(door)) continue;
                q.add(n);
            }
        }
        return out;
    }

    /** O pé em pé nesta coluna (o próprio bloco, um acima ou um abaixo), ou nulo. */
    @Nullable
    static BlockPos standable(ServerLevel level, BlockPos p) {
        for (int dy : new int[] {0, 1, -1}) {
            BlockPos q = p.above(dy);
            if (!level.isLoaded(q)) return null;
            BlockState feet = level.getBlockState(q), head = level.getBlockState(q.above()), below = level.getBlockState(q.below());
            if (feet.getBlock() instanceof DoorBlock) continue;
            if (!feet.getCollisionShape(level, q).isEmpty() || !head.getCollisionShape(level, q.above()).isEmpty()) continue;
            if (!feet.getFluidState().isEmpty()) continue;
            if (!below.isFaceSturdy(level, q.below(), Direction.UP) && !(below.getBlock() instanceof net.minecraft.world.level.block.BedBlock)
                    && !(below.getBlock() instanceof net.minecraft.world.level.block.SlabBlock)) continue;
            return q.immutable();
        }
        return null;
    }

    static boolean loaded(ServerLevel level, BlockPos c, int r) {
        for (int x = c.getX() - r; x <= c.getX() + r; x += 16)
            for (int z = c.getZ() - r; z <= c.getZ() + r; z += 16)
                if (!level.hasChunk(x >> 4, z >> 4)) return false;
        return level.hasChunk((c.getX() + r) >> 4, (c.getZ() + r) >> 4);
    }
}
