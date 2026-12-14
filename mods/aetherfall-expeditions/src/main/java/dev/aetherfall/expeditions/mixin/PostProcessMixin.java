package dev.aetherfall.expeditions.mixin;
import dev.aetherfall.expeditions.NativeAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ChunkAccess.class)
public class PostProcessMixin {
    @Inject(method="markPosForPostprocessing",at=@At("HEAD"),cancellable=true)
    private void expedition$defer(BlockPos pos,CallbackInfo ci){
        if(NativeAdapter.PLACING.get() && (Object)this instanceof LevelChunk chunk){
            chunk.addPackedPostProcess(ProtoChunk.packOffsetCoordinates(pos),chunk.getSectionIndex(pos.getY()));chunk.setUnsaved(true);ci.cancel();
        }
    }
}
