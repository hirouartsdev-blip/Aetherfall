package dev.minezinho.ward.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Small, rare groups on dry cave floors. Only called during new-chunk world generation. */
public final class ArcaneCrystalClusterFeature extends Feature<NoneFeatureConfiguration> {
    public ArcaneCrystalClusterFeature() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        var random = context.random();
        int placed = 0;
        for (int attempt = 0; attempt < 20 && placed < 4; attempt++) {
            BlockPos column = context.origin().offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3);
            for (int dy = 8; dy >= -8; dy--) {
                BlockPos pos = column.above(dy);
                if (pos.getY() < -56 || pos.getY() > -8 || !level.isEmptyBlock(pos)) continue;
                BlockPos floor = pos.below();
                var support = level.getBlockState(floor);
                if (!(support.is(BlockTags.STONE_ORE_REPLACEABLES) || support.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                        || support.is(WardCrystals.ORE.get()) || support.is(WardCrystals.DEEPSLATE_ORE.get()))) continue;
                int roll = random.nextInt(10);
                var cluster = roll < 5 ? WardCrystals.SMALL_CLUSTER.get()
                        : roll < 8 ? WardCrystals.MEDIUM_CLUSTER.get() : WardCrystals.LARGE_CLUSTER.get();
                var state = cluster.defaultBlockState().setValue(ArcaneCrystalClusterBlock.FACING, Direction.from2DDataValue(random.nextInt(4)));
                if (state.canSurvive(level, pos) && cluster.placeFormation(level,pos,state)) placed++;
                break;
            }
        }
        return placed > 0;
    }
}
