package dev.aetherfall.golems.golem;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Altura do chão perto de um ponto.
 * <p>
 * O heightmap do jogo dá o bloco mais alto da coluna, e isso erra embaixo de um teto (caverna, dentro de casa,
 * debaixo de uma ponte): o chão "pularia" para cima do teto e o golem tentaria ficar em pé lá em cima, preso no bloco.
 * Aqui, quando o heightmap está bem acima do ponto, procura o chão de verdade descendo a partir do ponto.
 */
public final class Ground {
    private Ground() {}

    /** Quanto acima do ponto ainda conta como chão (degraus). */
    private static final int UP = 4;
    /** Quanto abaixo do ponto procura chão antes de desistir. */
    private static final int DOWN = 32;

    /** Y da face de cima do chão na coluna (x, z), perto da altura {@code nearY}. */
    public static int top(Level level, int x, int z, double nearY) {
        int hm = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        int start = Mth.floor(nearY) + UP;
        if (hm <= start) {
            // céu aberto em cima: o heightmap está certo, menos na água (ele conta a superfície): desce até o fundo
            BlockPos.MutableBlockPos w = new BlockPos.MutableBlockPos(x, hm - 1, z);
            int y = hm;
            while (y > level.getMinBuildHeight() && hm - y < DOWN && !level.getBlockState(w).getFluidState().isEmpty()
                    && !level.getBlockState(w).blocksMotion()) {
                y--;
                w.setY(y - 1);
            }
            return y;
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, start, z);
        boolean air = !solid(level.getBlockState(p));
        for (int y = start - 1; y >= start - DOWN && y >= level.getMinBuildHeight(); y--) {
            p.setY(y);
            boolean s = solid(level.getBlockState(p));
            if (s && air) return y + 1; // primeiro bloco sólido com espaço livre em cima
            air = !s;
        }
        // nada achado descendo: se a coluna era pedra desde o começo (o pé está dentro da parede de um buraco),
        // o chão é o topo dessa parede, para cima; só se começou no ar é que é um poço fundo de verdade
        p.setY(start - 1);
        if (solid(level.getBlockState(p))) {
            for (int y = start; y <= hm; y++) {
                p.setY(y);
                if (!solid(level.getBlockState(p))) return y;
            }
            return hm;
        }
        return Math.min(hm, start - DOWN);
    }

    public static int top(Level level, double x, double z, double nearY) {
        return top(level, Mth.floor(x), Mth.floor(z), nearY);
    }

    private static boolean solid(BlockState s) {
        // água e lava não são chão: o golem de pedra afunda e anda pelo fundo
        return s.blocksMotion() && !(s.getBlock() instanceof LeavesBlock);
    }
}
