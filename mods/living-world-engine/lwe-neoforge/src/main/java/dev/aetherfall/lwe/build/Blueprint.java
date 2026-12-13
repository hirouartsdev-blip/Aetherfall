package dev.aetherfall.lwe.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Os blocos de uma estrutura, na ordem em que uma obra os coloca: primeiro os blocos inteiros de
 * baixo para cima, depois o que se apoia neles (tochas, portas, camas, lanternas, plantas).
 * {@code clear} são as posições que a estrutura quer vazias (ar dentro da casa).
 */
public record Blueprint(Vec3i size, List<Block> blocks, List<BlockPos> clear) {
    public record Block(BlockPos pos, BlockState state, @Nullable CompoundTag nbt) {}

    public Blueprint {
        blocks = List.copyOf(blocks);
        clear = List.copyOf(clear);
    }
}
