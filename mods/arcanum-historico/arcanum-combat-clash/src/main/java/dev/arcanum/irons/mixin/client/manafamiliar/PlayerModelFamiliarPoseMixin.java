package dev.arcanum.irons.mixin.client.manafamiliar;

import dev.arcanum.irons.client.manafamiliar.ManaFamiliarPlayerPose;
import dev.arcanum.irons.client.manafamiliar.ManaFamiliarVisuals;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Both observers and the local third-person view use the server-owned familiar idle clock. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelFamiliarPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void arcanum$affectionateIdle(LivingEntity entity, float limbSwing, float limbAmount,
                                         float age, float headYaw, float headPitch, CallbackInfo callback) {
        var model = (PlayerModel<?>) (Object) this;
        if (ManaFamiliarPlayerPose.firstPersonPass()) {
            // PlayerRenderer resets xRot before drawing a hand. The first-person wrapper owns all three axes.
            model.rightArm.xRot = model.rightArm.yRot = model.rightArm.zRot = 0;
            model.leftArm.xRot = model.leftArm.yRot = model.leftArm.zRot = 0;
            model.rightSleeve.copyFrom(model.rightArm);
            model.leftSleeve.copyFrom(model.leftArm);
            return;
        }
        if (!(entity instanceof Player owner) || !owner.isAlive() || owner.isUsingItem() || owner.swinging
                || !owner.getMainHandItem().isEmpty() || !owner.getOffhandItem().isEmpty()) return;
        var idle = ManaFamiliarVisuals.idlePose(owner.getUUID(), Math.clamp(age - entity.tickCount, 0, 1));
        if (!idle.petting()) return;
        var arms = ManaFamiliarPlayerPose.sample(idle);
        apply(model.rightArm, arms.right(), arms.blend());
        apply(model.leftArm, arms.left(), arms.blend());
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
    }

    private static void apply(ModelPart part, ManaFamiliarPlayerPose.Arm target, float blend) {
        part.xRot = Mth.lerp(blend, part.xRot, target.x());
        part.yRot = Mth.lerp(blend, part.yRot, target.y());
        part.zRot = Mth.lerp(blend, part.zRot, target.z());
    }
}
