package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.GolemConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Acabamento dos blocos quando encaixam no corpo:
 * <ul>
 *   <li>a magia transforma terra e grama em bloco de musgo (o visual "estátua antiga");</li>
 *   <li>as quinas de cima viram escada ou laje do mesmo material, quando existe, para arredondar a silhueta.</li>
 * </ul>
 */
public final class BlockFinish {
    private BlockFinish() {}

    private static final Map<Block, Optional<Block>> STAIRS = new HashMap<>();
    private static final Map<Block, Optional<Block>> SLABS = new HashMap<>();

    public static BlockState finish(BlockState state, GolemBlueprint.Part part, BlockPos voxel) {
        if (!GolemConfig.BEVEL_EDGES.get()) return state;

        GolemBlueprint.Cut cut = new GolemBlueprint.Cut();
        switch (GolemBlueprint.bevel(part, voxel, cut)) {
            case STAIRS -> {
                Optional<Block> stairs = variant(state.getBlock(), STAIRS, "_stairs");
                if (stairs.isPresent() && stairs.get().defaultBlockState().hasProperty(StairBlock.FACING)) {
                    return stairs.get().defaultBlockState()
                            .setValue(StairBlock.FACING, cut.facing)
                            .setValue(StairBlock.HALF, cut.upsideDown ? Half.TOP : Half.BOTTOM)
                            .setValue(StairBlock.SHAPE, cut.corner == 1 ? net.minecraft.world.level.block.state.properties.StairsShape.OUTER_LEFT
                                    : cut.corner == 2 ? net.minecraft.world.level.block.state.properties.StairsShape.OUTER_RIGHT
                                    : net.minecraft.world.level.block.state.properties.StairsShape.STRAIGHT);
                }
                // sem escada desse material: a quina de cima vira laje
                if (cut.corner != 0) {
                    Optional<Block> slab = variant(state.getBlock(), SLABS, "_slab");
                    if (slab.isPresent() && slab.get().defaultBlockState().hasProperty(SlabBlock.TYPE)) {
                        return slab.get().defaultBlockState().setValue(SlabBlock.TYPE, cut.upsideDown ? SlabType.TOP : SlabType.BOTTOM);
                    }
                }
            }
            case SLAB -> {
                Optional<Block> slab = variant(state.getBlock(), SLABS, "_slab");
                if (slab.isPresent() && slab.get().defaultBlockState().hasProperty(SlabBlock.TYPE)) {
                    return slab.get().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
                }
            }
            default -> {}
        }
        return state;
    }

    /** A magia transforma terra e grama em musgo assim que o bloco é arrancado. */
    public static BlockState refineSoil(BlockState state) {
        if (!GolemConfig.REFINE_SOIL.get()) return state;
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM) || state.is(Blocks.DIRT_PATH)
                || state.is(Blocks.ROOTED_DIRT)) {
            return Blocks.MOSS_BLOCK.defaultBlockState();
        }
        return state;
    }

    /**
     * Acha a escada/laje do mesmo material pelo nome do bloco:
     * stone → stone_stairs, stone_bricks → stone_brick_stairs, oak_planks → oak_stairs, …
     */
    private static Optional<Block> variant(Block block, Map<Block, Optional<Block>> cache, String suffix) {
        return cache.computeIfAbsent(block, b -> {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            String path = id.getPath();
            String[] candidates = {
                    path + suffix,
                    path.endsWith("s") ? path.substring(0, path.length() - 1) + suffix : null, // bricks → brick_stairs
                    path.endsWith("_planks") ? path.substring(0, path.length() - "_planks".length()) + suffix : null,
                    path.endsWith("_block") ? path.substring(0, path.length() - "_block".length()) + suffix : null,
            };
            for (String c : candidates) {
                if (c == null) continue;
                Optional<Block> found = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), c));
                if (found.isPresent() && found.get() != Blocks.AIR) return found;
            }
            return Optional.empty();
        });
    }
}
