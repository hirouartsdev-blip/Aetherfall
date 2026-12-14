package dev.minezinho.ward.defense.mixin;

import dev.minezinho.ward.defense.WardDefense;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(Entity.class)
abstract class EntityBarrierMixin {
    @Unique private boolean ward$correcting;

    @ModifyVariable(method="move", at=@At("HEAD"), argsOnly=true)
    private Vec3 ward$clipMovement(Vec3 movement) {
        return WardDefense.clipMovement((Entity)(Object)this,movement);
    }

    @Inject(method="setPos(DDD)V",at=@At("HEAD"),cancellable=true)
    private void ward$position(double x,double y,double z,CallbackInfo ci) {
        if (ward$correcting) return;
        Entity self=(Entity)(Object)this;
        Vec3 requested=new Vec3(x,y,z).subtract(self.position());
        Vec3 permitted=WardDefense.clipMovement(self,requested);
        if (requested.distanceToSqr(permitted)<1e-12) return;
        ward$correcting=true;
        try {
            Vec3 next=self.position().add(permitted);
            self.setPos(next.x,next.y,next.z);
            if (self instanceof ServerPlayer player && player.connection!=null)
                player.connection.teleport(next.x,next.y,next.z,player.getYRot(),player.getXRot());
        } finally { ward$correcting=false; }
        ci.cancel();
    }

    @Inject(method="setPosRaw",at=@At("HEAD"),cancellable=true)
    private void ward$rawPosition(double x,double y,double z,CallbackInfo ci) {
        if (ward$correcting) return;
        Entity self=(Entity)(Object)this;
        Vec3 requested=new Vec3(x,y,z).subtract(self.position());
        Vec3 permitted=WardDefense.clipMovement(self,requested);
        if (requested.distanceToSqr(permitted)<1e-12) return;
        ward$correcting=true;
        try {
            Vec3 next=self.position().add(permitted);
            self.setPos(next.x,next.y,next.z);
            if (self instanceof ServerPlayer player && player.connection!=null)
                player.connection.teleport(next.x,next.y,next.z,player.getYRot(),player.getXRot());
        } finally { ward$correcting=false; }
        ci.cancel();
    }

    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",at=@At("HEAD"),cancellable=true)
    private void ward$teleport(ServerLevel target,double x,double y,double z,Set<RelativeMovement> relative,float yaw,float pitch,CallbackInfoReturnable<Boolean> cir) {
        if (WardDefense.denyTeleport((Entity)(Object)this,target,new Vec3(x,y,z))) cir.setReturnValue(false);
    }

    @Inject(method="changeDimension",at=@At("HEAD"),cancellable=true)
    private void ward$dimension(DimensionTransition transition,CallbackInfoReturnable<Entity> cir) {
        if (WardDefense.denyTeleport((Entity)(Object)this,transition.newLevel(),transition.pos())) cir.setReturnValue(null);
    }

    @Inject(method="setRemainingFireTicks",at=@At("HEAD"),cancellable=true)
    private void ward$fire(int ticks,CallbackInfo ci) {
        Entity self=(Entity)(Object)this;
        if (ticks>self.getRemainingFireTicks() && WardDefense.deniesEffect(self,null,null)) ci.cancel();
    }
    @Inject(method="setTicksFrozen",at=@At("HEAD"),cancellable=true)
    private void ward$freeze(int ticks,CallbackInfo ci) {
        Entity self=(Entity)(Object)this;
        if (ticks>self.getTicksFrozen() && WardDefense.deniesEffect(self,null,null)) ci.cancel();
    }
}
