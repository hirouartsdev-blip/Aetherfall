package dev.aetherfall.lwe.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Os blocos de uma construção, na ordem da obra: primeiro os blocos inteiros, de baixo para cima;
 * depois o que se apoia neles (portas, tochas, camas, escadas de mão). {@link #air()} são os espaços
 * vazios de dentro (onde o mato é limpo).
 */
public record Blueprint(int sizeX, int sizeY, int sizeZ, List<Entry> blocks, List<BlockPos> air) {
    public record Entry(BlockPos pos, BlockState state) {}

    public Blueprint {
        blocks = List.copyOf(blocks);
        air = List.copyOf(air);
    }
}
