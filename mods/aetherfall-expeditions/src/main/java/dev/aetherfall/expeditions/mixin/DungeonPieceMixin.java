package dev.aetherfall.expeditions.mixin;
import dev.aetherfall.expeditions.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
/** Dimension-local solid shells. Never changes Dungeon Crawl's global SOLID config. */
@Mixin(targets="xiroc.dungeoncrawl.dungeon.piece.DungeonPiece",remap=false)
public class DungeonPieceMixin {
    @WrapOperation(method="placeBlock",at=@At(value="INVOKE",target="Lnet/neoforged/neoforge/common/ModConfigSpec$BooleanValue;get()Ljava/lang/Object;"))
    private Object expedition$solid(ModConfigSpec.BooleanValue value,Operation<Object> original){
        if(NativeAdapter.PLACING.get() && value==xiroc.dungeoncrawl.config.Config.SOLID)return Boolean.TRUE;
        return original.call(value);
    }
}
