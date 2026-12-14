package dev.aetherfall.experiment.dh.mixin;

import com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IServerLevelWrapper;
import java.util.concurrent.ConcurrentHashMap;
import dev.aetherfall.experiment.dh.MaterialMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator_neoforge", remap = false)
public abstract class RoughMaterialMixin {
    @Shadow @Final private IServerLevelWrapper serverLevelWrapper;
    @Shadow @Final private ConcurrentHashMap<IBiomeWrapper, ?> biomeToBlockWrapper;

    @Inject(method = "getSurfaceBlockState", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void aetherfall$knownMaterial(IBiomeWrapper biome, int blockX, int blockZ,
                                        CallbackInfoReturnable<IBlockStateWrapper> callback) {
        IBlockStateWrapper state = MaterialMap.find(biome, serverLevelWrapper);
        if (state != null) callback.setReturnValue(state);
    }

    @Inject(method = "getSurfaceBlockState", at = @At("RETURN"), require = 1, remap = false)
    private void aetherfall$recordMaterial(IBiomeWrapper biome, int blockX, int blockZ,
                                         CallbackInfoReturnable<IBlockStateWrapper> callback) {
        MaterialMap.observe(biome, callback.getReturnValue(), serverLevelWrapper);
    }

    @Inject(method = "close", at = @At("HEAD"), require = 1, remap = false)
    private void aetherfall$flushMaterialMap(CallbackInfo callback) {
        // One calibration batch can improve several neighboring biome entries.
        // Persist the final actual DH cache, not only the first requested biome.
        biomeToBlockWrapper.forEach((biome, pair) -> {
            if (pair instanceof MaterialPairAccessor accessor) {
                MaterialMap.observe(biome, accessor.aetherfall$material(), serverLevelWrapper);
            }
        });
        MaterialMap.close(serverLevelWrapper);
    }
}
