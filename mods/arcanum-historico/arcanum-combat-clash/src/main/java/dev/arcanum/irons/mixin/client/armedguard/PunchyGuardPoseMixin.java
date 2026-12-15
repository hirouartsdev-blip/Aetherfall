package dev.arcanum.irons.mixin.client.armedguard;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.armedguard.ArmedGuardPose;
import dev.arcanum.irons.client.armedguard.ArmedGuardFirstPerson;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Punchy's native FP pass precedes RenderHandEvent; transform its existing draws in place. */
@Pseudo
@Mixin(targets = "punchy.client.render.PunchyArmRenderer", remap = false)
public abstract class PunchyGuardPoseMixin {
    // Punchy calls setupAnim before its arm draws. Scope the entire pass so third-person idle styles
    // cannot leak into that model preparation; the native-arm transforms below remain authoritative.
    @Inject(method = "renderFirstPersonInternal", at = @At("HEAD"), require = 0, remap = false)
    private static void arcanum$beginNativeFirstPerson(ItemInHandRenderer renderer, LocalPlayer player,
            float partialTick, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        ArmedGuardPose.beginFirstPerson();
    }

    @Inject(method = "renderFirstPersonInternal", at = @At("RETURN"), require = 0, remap = false)
    private static void arcanum$endNativeFirstPerson(ItemInHandRenderer renderer, LocalPlayer player,
            float partialTick, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        ArmedGuardPose.endFirstPerson();
    }

    /** At this point Punchy has calculated the arm matrices but has not drawn either original arm. */
    @Inject(method = "renderFirstPersonInternal", at = @At(value = "INVOKE", target =
            "Lpunchy/client/render/PunchyArmRenderer;getPlayerTexture(Lnet/minecraft/client/player/AbstractClientPlayer;)Lnet/minecraft/resources/ResourceLocation;", remap = false), require = 0, remap = false)
    private static void arcanum$showExistingSupport(ItemInHandRenderer renderer, LocalPlayer player,
            float partialTick, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback,
            @Local(index = 7) PlayerModel<?> model,
            @Local(index = 50) LocalBooleanRef rightVisible,
            @Local(index = 51) LocalBooleanRef leftVisible) {
        if (!ArmedGuardPose.needsSupportHand(player, partialTick)) return;
        // Only restore Punchy's original empty supporting arm; never duplicate the weapon or an arm draw.
        if (player.getMainArm() == HumanoidArm.RIGHT) {
            leftVisible.set(true); model.leftArm.visible = true; model.leftSleeve.visible = true;
        } else {
            rightVisible.set(true); model.rightArm.visible = true; model.rightSleeve.visible = true;
        }
    }

    @WrapOperation(method = "renderFirstPersonInternal", at = @At(value = "INVOKE", target =
            "Lpunchy/client/render/PunchyArmRenderer;renderArm(Lnet/minecraft/client/model/PlayerModel;Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/resources/ResourceLocation;ZF)V", remap = false), require = 0, remap = false)
    private static void arcanum$guardNativeArm(PlayerModel<?> model, AbstractClientPlayer player, HumanoidArm arm,
            PoseStack pose, MultiBufferSource buffers, int light, ResourceLocation skin, boolean slim,
            float partialTick, Operation<Void> original) {
        pose.pushPose();
        ArmedGuardPose.beginFirstPerson();
        try {
            ArmedGuardPose.applyPunchyFirstPerson(player, arm, partialTick, pose,
                    arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm);
            original.call(model, player, arm, pose, buffers, light, skin, slim, partialTick);
            if ((arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm).visible)
                ArmedGuardPose.noteNativeArm(arm);
        } finally { ArmedGuardPose.endFirstPerson(); pose.popPose(); }
    }

    @WrapOperation(method = "renderFirstPersonInternal", at = @At(value = "INVOKE", target =
            "Lpunchy/client/render/PunchyArmRenderer;renderArmArmor(Lnet/minecraft/client/model/PlayerModel;Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IZF)V", remap = false), require = 0, remap = false)
    private static void arcanum$guardNativeArmor(PlayerModel<?> model, AbstractClientPlayer player, HumanoidArm arm,
            PoseStack pose, MultiBufferSource buffers, int light, boolean slim, float partialTick,
            Operation<Void> original) {
        pose.pushPose();
        ArmedGuardPose.beginFirstPerson();
        try {
            ArmedGuardPose.applyPunchyFirstPerson(player, arm, partialTick, pose,
                    arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm);
            original.call(model, player, arm, pose, buffers, light, slim, partialTick);
        } finally { ArmedGuardPose.endFirstPerson(); pose.popPose(); }
    }

    @WrapOperation(method = "renderFirstPersonInternal", at = @At(value = "INVOKE", target =
            "Lpunchy/client/render/PunchyArmRenderer;renderItemInHand(Lnet/minecraft/client/renderer/ItemInHandRenderer;Lnet/minecraft/client/model/PlayerModel;Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILorg/joml/Matrix4f;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;F)V", remap = false), require = 0, remap = false)
    private static void arcanum$guardNativeWeapon(ItemInHandRenderer renderer, PlayerModel<?> model,
            LocalPlayer player, HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light,
            Matrix4f particleRoot, ModelPart item, ModelPart grip, ModelPart pivot, float partialTick,
            Operation<Void> original) {
        pose.pushPose();
        ArmedGuardPose.beginFirstPerson();
        try (var scope = ArmedGuardFirstPerson.beginWeapon(player, partialTick, pose, true)) {
            original.call(renderer, model, player, arm, pose, buffers, light, particleRoot,
                    item, grip, pivot, partialTick);
        } finally { ArmedGuardPose.endFirstPerson(); pose.popPose(); }
    }
}
