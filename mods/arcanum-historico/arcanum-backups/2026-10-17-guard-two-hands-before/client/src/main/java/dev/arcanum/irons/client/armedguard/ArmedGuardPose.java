package dev.arcanum.irons.client.armedguard;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/** Moves the existing skin arm and its held weapon; it never renders an extra body or arm. */
public final class ArmedGuardPose {
    private static final ThreadLocal<Integer> FIRST_PERSON = ThreadLocal.withInitial(() -> 0);

    public static void beginFirstPerson() { FIRST_PERSON.set(FIRST_PERSON.get() + 1); }
    public static void endFirstPerson() {
        int depth = FIRST_PERSON.get() - 1;
        if (depth <= 0) FIRST_PERSON.remove(); else FIRST_PERSON.set(depth);
    }
    public static boolean firstPersonPass() { return FIRST_PERSON.get() > 0; }

    public static void applyThirdPerson(PlayerModel<?> model, Player player, float partialTick) {
        applyHumanoid(model, player, partialTick);
        if (ArmedGuardClient.motion(player, partialTick) == null) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        (right ? model.rightSleeve : model.leftSleeve).copyFrom(right ? model.rightArm : model.leftArm);
    }

    public static void applyHumanoid(HumanoidModel<?> model, Player player, float partialTick) {
        var motion = ArmedGuardClient.motion(player, partialTick);
        if (motion == null || firstPersonPass()) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        applyArm(right ? model.rightArm : model.leftArm, player, motion);
    }

    public static void applyArm(ModelPart arm, Player player, ArmedGuardMotion.Pose motion) {
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        float hand = right ? 1 : -1;
        arm.xRot = Mth.lerp(motion.blend(), arm.xRot, -1.22F - motion.recoil() * .22F);
        arm.yRot = Mth.lerp(motion.blend(), arm.yRot, hand * (-.34F + motion.side() * .13F));
        arm.zRot = Mth.lerp(motion.blend(), arm.zRot, hand * (.56F + motion.side() * .24F));
        var initial = arm.getInitialPose();
        arm.x = Mth.lerp(motion.blend(), arm.x, initial.x);
        arm.y = Mth.lerp(motion.blend(), arm.y, initial.y);
        arm.z = Mth.lerp(motion.blend(), arm.z, initial.z);
    }

    public static boolean applyFirstPerson(Player player, HumanoidArm arm, float partialTick, PoseStack pose) {
        Minecraft minecraft = Minecraft.getInstance();
        var camera = minecraft.gameRenderer.getMainCamera();
        if (player != minecraft.player || arm != player.getMainArm() || !minecraft.options.getCameraType().isFirstPerson()
                || camera.isDetached() || camera.getEntity() != player) return false;
        var motion = ArmedGuardClient.motion(player, partialTick);
        if (motion == null) return false;
        float hand = arm == HumanoidArm.RIGHT ? 1 : -1;
        float blend = motion.blend();
        pose.translate(-hand * .10F * blend, (.15F + .04F * motion.recoil()) * blend, -.06F * blend);
        pose.mulPose(Axis.XP.rotationDegrees((-20 - 6 * motion.recoil()) * blend));
        pose.mulPose(Axis.YP.rotationDegrees(-hand * 16 * blend));
        pose.mulPose(Axis.ZP.rotationDegrees(hand * (27 + 17 * motion.side()) * blend));
        return true;
    }

    private ArmedGuardPose() {}
}
