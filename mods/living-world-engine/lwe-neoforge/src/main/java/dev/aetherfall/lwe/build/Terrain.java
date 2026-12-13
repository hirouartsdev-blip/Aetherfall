package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.sim.build.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Preparo do terreno antes da obra: nada de casa flutuando nem enterrada.
 *
 * <ul>
 *   <li><b>Dentro do lote:</b> o chão fica firme até o piso. Buracos embaixo do piso viram terra, e a
 *       borda vira pedregulho quando a fundação fica alta (aparece como alicerce). Terra e pedra natural
 *       acima do piso, onde a construção não põe bloco, são cavadas.</li>
 *   <li><b>Em volta ({@link #MARGIN} blocos):</b> o terreno desce ou sobe em rampa até a altura do
 *       vizinho de fora, para a casa não ficar no fundo de um buraco nem em cima de um degrau.</li>
 * </ul>
 *
 * <p>O plano é recalculado a partir do mundo a cada passada e só lista o que ainda falta, então não
 * precisa ir para o save: o trabalho continua de onde parou depois de reiniciar. O terreno em volta
 * se apoia na faixa logo depois da margem, que nunca é mexida; por isso o plano termina vazio.
 *
 * <p>Só troca blocos naturais ({@link BuildPlacer#natural}); obra de jogador e árvores ficam.
 */
public final class Terrain {
    /** Faixa em volta do lote que é aplainada em rampa. */
    static final int MARGIN = 2;
    /** Fundo máximo de um vão embaixo do piso que a obra aceita encher. */
    static final int MAX_FILL = 6;
    /** Altura acima do telhado que fica livre de terra (para não sobrar barranco encostado). */
    static final int HEADROOM = 2;

    public record Change(BlockPos pos, BlockState state) {}

    private Terrain() {}

    /** O que ainda falta mexer no terreno, até {@code limit} mudanças, na ordem certa (de baixo para cima). */
    static List<Change> plan(ServerLevel level, Blueprint bp, Building b, int limit) {
        List<Change> out = new ArrayList<>();
        BuildPlacer.Placement pl = new BuildPlacer.Placement(bp.size(), b);
        Set<BlockPos> owned = new HashSet<>();
        for (Blueprint.Block blk : bp.blocks()) owned.add(pl.world(blk.pos()));
        int y0 = b.y(), top = y0 + bp.size().getY() - 1 + HEADROOM;
        int w = b.sizeX(), d = b.sizeZ();
        for (int dx = -MARGIN; dx < w + MARGIN && out.size() < limit; dx++) {
            for (int dz = -MARGIN; dz < d + MARGIN && out.size() < limit; dz++) {
                int x = b.x() + dx, z = b.z() + dz;
                LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (c == null) return out;
                boolean inside = dx >= 0 && dz >= 0 && dx < w && dz < d;
                boolean edge = inside && (dx == 0 || dz == 0 || dx == w - 1 || dz == d - 1);
                // Faixa de fora (nunca mexida): dá a altura e o tipo de chão em volta.
                int ox = dx < 0 ? b.x() - MARGIN - 1 : dx >= w ? b.x() + w + MARGIN : x;
                int oz = dz < 0 ? b.z() - MARGIN - 1 : dz >= d ? b.z() + d + MARGIN : z;
                LevelChunk oc = level.getChunkSource().getChunkNow(ox >> 4, oz >> 4);
                if (oc == null) return out;
                int outer = BuildPlacer.surface(oc, ox, oz) - 1;   // bloco de chão de fora
                BlockState outerState = oc.getBlockState(new BlockPos(ox, outer, oz));
                // Tronco, obra de alguém ou muro em volta não é chão: ali a rampa fica no nível do piso.
                if (!BuildPlacer.natural(outerState)) outer = y0;
                outer = Math.max(y0 - MAX_FILL, Math.min(y0 + MAX_FILL, outer));
                BlockState skin = skin(outerState);
                BlockState fill = filler(skin);
                int target;   // altura do chão nesta coluna (último bloco sólido)
                if (inside) {
                    target = y0;
                } else {
                    int ring = Math.max(Math.max(-dx, dx - (w - 1)), Math.max(-dz, dz - (d - 1)));   // 1..MARGIN
                    target = y0 + Math.round((outer - y0) * ring / (float) (MARGIN + 1));
                }
                column(level, c, x, z, target, top, inside, edge, owned, skin, fill, out, limit);
            }
        }
        return out;
    }

    private static void column(ServerLevel level, LevelChunk c, int x, int z, int target, int top, boolean inside,
                               boolean edge, Set<BlockPos> owned, BlockState skin, BlockState fill,
                               List<Change> out, int limit) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // Encher de baixo para cima: acha o chão firme embaixo do alvo.
        int y = target;
        while (y > target - MAX_FILL && open(c.getBlockState(p.set(x, y, z)))) y--;
        int depth = target - y;
        // Sem chão firme a até MAX_FILL blocos (caverna, penhasco): não enche, para não fazer terra no ar.
        boolean grounded = !open(c.getBlockState(p.set(x, y, z)));
        for (int k = y + 1; grounded && k <= target && out.size() < limit; k++) {
            BlockPos at = new BlockPos(x, k, z);
            if (owned.contains(at)) continue;   // a própria construção põe esse bloco
            BlockState here = c.getBlockState(at);
            if (!open(here) || !BuildPlacer.natural(here)) continue;
            BlockState want = k == target ? skin : edge && depth >= 2 ? Blocks.COBBLESTONE.defaultBlockState() : fill;
            out.add(new Change(at, want));
        }
        // O topo do chão aparece: terra nua no topo vira a "pele" de fora (grama, areia...).
        if (!owned.contains(p.set(x, target, z))) {
            BlockState here = c.getBlockState(p);
            if (here.is(Blocks.DIRT) && !skin.is(Blocks.DIRT) && BuildPlacer.natural(here) && out.size() < limit
                    && open(c.getBlockState(p.set(x, target + 1, z)))) {
                out.add(new Change(new BlockPos(x, target, z), skin));
            }
        }
        // Cavar o que sobra acima do chão (de cima para baixo, para não deixar nada pendurado).
        int roof = inside ? top : Math.max(target, c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15));
        for (int k = roof; k > target && out.size() < limit; k--) {
            BlockPos at = new BlockPos(x, k, z);
            BlockState here = c.getBlockState(at);
            // Onde a construção vai pôr um bloco, o que é natural sai antes também (mato dentro de casa não espera a tocha).
            if (owned.contains(at) && !here.canBeReplaced() && !here.is(BlockTags.DIRT) && !here.is(BlockTags.BASE_STONE_OVERWORLD)) continue;
            if (here.isAir() || !BuildPlacer.natural(here)) continue;
            out.add(new Change(at, Blocks.AIR.defaultBlockState()));
        }
    }

    /** Vão que pode ser enchido: ar, mato, flores, neve fina. */
    static boolean open(BlockState st) {
        return st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty();
    }

    /** O bloco de cima do chão em volta, se servir de chão (grama, areia, neve…); senão, grama. */
    static BlockState skin(BlockState outer) {
        if (outer.is(Blocks.GRASS_BLOCK) || outer.is(Blocks.PODZOL) || outer.is(Blocks.MYCELIUM) || outer.is(Blocks.COARSE_DIRT)
                || outer.is(Blocks.SAND) || outer.is(Blocks.RED_SAND) || outer.is(Blocks.SNOW_BLOCK) || outer.is(Blocks.MUD)
                || outer.is(BlockTags.BASE_STONE_OVERWORLD) || outer.is(BlockTags.TERRACOTTA) || outer.is(Blocks.DIRT)) {
            return outer.getBlock().defaultBlockState();
        }
        return Blocks.GRASS_BLOCK.defaultBlockState();
    }

    /** Recheio embaixo da pele. Areia e cascalho caem, então embaixo de areia vai arenito. */
    static BlockState filler(BlockState skin) {
        if (skin.is(Blocks.SAND)) return Blocks.SANDSTONE.defaultBlockState();
        if (skin.is(Blocks.RED_SAND)) return Blocks.RED_SANDSTONE.defaultBlockState();
        if (skin.is(BlockTags.BASE_STONE_OVERWORLD) || skin.is(BlockTags.TERRACOTTA)) return skin;
        return Blocks.DIRT.defaultBlockState();
    }

    /** Aplica as mudanças. Devolve quantas fez. */
    static int apply(ServerLevel level, List<Change> changes) {
        for (Change ch : changes) level.setBlock(ch.pos(), ch.state(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return changes.size();
    }
}
