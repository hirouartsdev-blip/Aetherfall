package dev.minezinho.ward.defense.mixin;

import dev.minezinho.ward.defense.WardDefense;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Intercepts only after vanilla thread, coordinate, pending-teleport and speed
 * validation has succeeded. A physical ward contact is a normal correction,
 * so it must not be mistaken for an invalid movement packet or airborne cheat. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class PlayerMovementPacketMixin {
    @Shadow public ServerPlayer player;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Shadow private double lastGoodX;
    @Shadow private double lastGoodY;
    @Shadow private double lastGoodZ;
    @Shadow private boolean clientIsFloating;
    @Shadow private int aboveGroundTickCount;

    @Inject(method="handleMovePlayer",at=@At(value="INVOKE",
            target="Lnet/minecraft/server/level/ServerPlayer;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"),cancellable=true)
    private void ward$contact(ServerboundMovePlayerPacket packet,CallbackInfo ci) {
        if (awaitingPositionFromClient!=null) return;
        // Match the already validated/clamped vanilla target and its movement
        // since last accepted packet; don't change vanilla movement thresholds.
        Vec3 requested=new Vec3(
                Mth.clamp(packet.getX(player.getX()),-3.0E7,3.0E7)-lastGoodX,
                Mth.clamp(packet.getY(player.getY()),-2.0E7,2.0E7)-lastGoodY,
                Mth.clamp(packet.getZ(player.getZ()),-3.0E7,3.0E7)-lastGoodZ);
        Vec3 permitted=WardDefense.clipMovement(player,requested);
        if (permitted.distanceToSqr(requested)<1e-12) return;
        Vec3 before=player.position();
        player.move(MoverType.PLAYER,permitted); // retain ordinary block collisions
        Vec3 actual=player.position().subtract(before);
        player.setOnGroundWithMovement(packet.isOnGround(),actual);
        player.doCheckFallDamage(actual.x,actual.y,actual.z,packet.isOnGround());
        player.setKnownMovement(actual);
        player.checkMovementStatistics(actual.x,actual.y,actual.z);
        player.serverLevel().getChunkSource().move(player);
        lastGoodX=player.getX();lastGoodY=player.getY();lastGoodZ=player.getZ();
        clientIsFloating=false;aboveGroundTickCount=0;
        ((ServerGamePacketListenerImpl)(Object)this).teleport(player.getX(),player.getY(),player.getZ(),
                Mth.wrapDegrees(packet.getYRot(player.getYRot())),Mth.wrapDegrees(packet.getXRot(player.getXRot())));
        ci.cancel();
    }
}
