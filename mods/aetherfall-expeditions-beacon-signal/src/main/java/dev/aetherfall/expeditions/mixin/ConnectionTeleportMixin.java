package dev.aetherfall.expeditions.mixin;
import dev.aetherfall.expeditions.*;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ServerGamePacketListenerImpl.class)
public class ConnectionTeleportMixin {
    @Inject(method="teleport(DDDFFLjava/util/Set;)V",at=@At("HEAD"),cancellable=true)
    private void expedition$internalBoundary(double x,double y,double z,float yaw,float pitch,Set<RelativeMovement> flags,CallbackInfo ci){
        if(ExpeditionService.AUTHORIZED.get())return;
        var player=((ServerGamePacketListenerImpl)(Object)this).player;
        if(!player.level().dimension().equals(ExpeditionService.VOID))return;
        var data=ExpeditionData.get(player.getServer());var i=data.instances.get(data.assignments.get(player.getUUID()));
        double targetX=flags.contains(RelativeMovement.X)?player.getX()+x:x;
        double targetY=flags.contains(RelativeMovement.Y)?player.getY()+y:y;
        double targetZ=flags.contains(RelativeMovement.Z)?player.getZ()+z:z;
        if(i==null||!i.open()||!i.contains(BlockPos.containing(targetX,targetY,targetZ)))ci.cancel();
    }
}
