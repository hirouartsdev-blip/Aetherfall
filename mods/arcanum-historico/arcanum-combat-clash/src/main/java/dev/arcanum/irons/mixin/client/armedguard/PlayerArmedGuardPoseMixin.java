package dev.arcanum.irons.mixin.client.armedguard;

import dev.arcanum.irons.client.armedguard.ArmedGuardPose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class PlayerArmedGuardPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void arcanum$guardPose(LivingEntity entity, float walk, float walkAmount, float age,
                                   float headYaw, float headPitch, CallbackInfo callback) {
        if (entity instanceof Player player) ArmedGuardPose.applyThirdPerson((PlayerModel<?>) (Object) this,
                player, Math.clamp(age - player.tickCount, 0, 1));
    }
}
