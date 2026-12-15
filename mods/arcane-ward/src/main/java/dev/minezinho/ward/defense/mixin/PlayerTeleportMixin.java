package dev.minezinho.ward.defense.mixin;

import dev.minezinho.ward.defense.WardDefense;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(ServerPlayer.class)
abstract class PlayerTeleportMixin {
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",at=@At("HEAD"),cancellable=true)
    private void ward$teleport(ServerLevel target,double x,double y,double z,Set<RelativeMovement> relative,float yaw,float pitch,CallbackInfoReturnable<Boolean> cir) {
        if (WardDefense.denyTeleport((ServerPlayer)(Object)this,target,new Vec3(x,y,z))) cir.setReturnValue(false);
    }
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V",at=@At("HEAD"),cancellable=true)
    private void ward$teleportVoid(ServerLevel target,double x,double y,double z,float yaw,float pitch,CallbackInfo ci) {
        if (WardDefense.denyTeleport((ServerPlayer)(Object)this,target,new Vec3(x,y,z))) ci.cancel();
    }
    @Inject(method="changeDimension",at=@At("HEAD"),cancellable=true)
    private void ward$dimension(DimensionTransition transition,CallbackInfoReturnable<Entity> cir) {
        if (WardDefense.denyTeleport((ServerPlayer)(Object)this,transition.newLevel(),transition.pos())) cir.setReturnValue(null);
    }
}
