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
}
