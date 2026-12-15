package dev.aetherfall.expeditions.mixin;
import dev.aetherfall.expeditions.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ServerPlayer.class)
public class PlayerTeleportMixin {
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V",at=@At("HEAD"),cancellable=true)
    private void expedition$boundary(ServerLevel target,double x,double y,double z,float yaw,float pitch,CallbackInfo ci){
        if(ExpeditionService.AUTHORIZED.get())return;
        var player=(ServerPlayer)(Object)this;
        if(!target.dimension().equals(ExpeditionService.VOID)&&!player.level().dimension().equals(ExpeditionService.VOID))return;
        var data=ExpeditionData.get(target.getServer());var i=data.instances.get(data.assignments.get(player.getUUID()));
        if(i==null||!i.open()||!target.dimension().equals(ExpeditionService.VOID)||!player.level().dimension().equals(ExpeditionService.VOID)||!i.contains(BlockPos.containing(x,y,z)))ci.cancel();
    }
}
