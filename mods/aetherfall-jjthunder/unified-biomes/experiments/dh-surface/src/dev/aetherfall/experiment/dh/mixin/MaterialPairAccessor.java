package dev.aetherfall.experiment.dh.mixin;

import com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator$BlockCountPair_neoforge", remap = false)
public interface MaterialPairAccessor {
    @Accessor("blockStateWrapper") IBlockStateWrapper aetherfall$material();
}
