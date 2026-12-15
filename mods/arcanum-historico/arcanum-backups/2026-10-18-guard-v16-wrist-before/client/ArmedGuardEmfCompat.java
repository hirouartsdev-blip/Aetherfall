package dev.arcanum.irons.client.armedguard;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import traben.entity_model_features.EMFAnimationApi;
import traben.entity_model_features.models.animation.state.EMFBipedPose;

/** Isolated optional EMF API integration; Fresh Animations keeps its model, face, body and locomotion. */
final class ArmedGuardEmfCompat {
    static void register() {
        try {
            EMFAnimationApi.registerAnimationHook(new EMFAnimationApi.EMFAnimationHook() {
                @Override
                public void onAnimationEnd(AnimationContext context, boolean cancelled) {
                    Minecraft minecraft = Minecraft.getInstance();
                    // EMFModelPartRoot.receiveAnimationHandler passes its cancellation flag, not an "animated" flag.
                    // A normal Fresh Animations render calls this with false after its arm rotations were written.
                    if (cancelled || context.error() != null || ArmedGuardPose.firstPersonPass()
                            || minecraft.level == null || context.activeState() == null
                            || !context.activeState().isPlayer() || context.animatingModelRoot() == null) return;
                    Player player = minecraft.level.getPlayerByUUID(context.activeState().uuid());
                    if (player == null) return;
                    float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
                    var motion = ArmedGuardClient.motion(player, partialTick);
                    if (!ArmedGuardEmfPolicy.shouldApply(cancelled, context.error() != null,
                            ArmedGuardPose.firstPersonPass(), motion != null)) return;
                    var parts = context.animatingModelRoot().getAllVanillaPartsByNameEMF();
                    boolean right = player.getMainArm() == HumanoidArm.RIGHT;
                    var arm = parts.get(right ? "right_arm" : "left_arm");
                    if (arm == null) return;
                    ArmedGuardPose.applyArm(arm, player, motion);
                    var sleeve = parts.get(right ? "right_sleeve" : "left_sleeve");
                    if (sleeve != null) sleeve.copyFrom(arm);
                    if (dev.arcanum.irons.armedguard.ArmedGuardModule.usesTwoHands(player.getMainHandItem())) {
                        var support = parts.get(right ? "left_arm" : "right_arm");
                        if (support != null) {
                            ArmedGuardPose.applyArm(support, player, motion, true);
                            var supportSleeve = parts.get(right ? "left_sleeve" : "right_sleeve");
                            if (supportSleeve != null) supportSleeve.copyFrom(support);
                        }
                    }
                }

                @Override
                public void onBipedPoseCopyEnd(EMFBipedPose pose, HumanoidModel<?> model, boolean cancelled) {
                    // EMFBipedPose.applyTo also passes "cancelled": successful armour copies arrive with false.
                    if (cancelled || ArmedGuardPose.firstPersonPass()) return;
                    var entity = EMFAnimationApi.getCurrentEntity();
                    if (!(entity instanceof Player player)) return;
                    float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
                    if (!ArmedGuardEmfPolicy.shouldApply(cancelled, false, ArmedGuardPose.firstPersonPass(),
                            ArmedGuardClient.motion(player, partialTick) != null)) return;
                    if (model instanceof PlayerModel<?> playerModel) ArmedGuardPose.applyThirdPerson(playerModel, player, partialTick);
                    else ArmedGuardPose.applyHumanoid(model, player, partialTick);
                }
            });
        } catch (Exception | LinkageError exception) {
            LogUtils.getLogger().warn("Arcanum armed guard: EMF animation hook unavailable; native guard rendering remains active", exception);
        }
    }

    private ArmedGuardEmfCompat() {}
}
