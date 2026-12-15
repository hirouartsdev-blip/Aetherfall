package dev.arcanum.irons.client.armedguard;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.arcanum.irons.armedguard.ArmedGuardModule;
import dev.arcanum.irons.client.combatclash.CombatClashPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Moves the existing skin arm and its held weapon; it never renders an extra body or arm. */
public final class ArmedGuardPose {
    private static final ThreadLocal<Integer> FIRST_PERSON = ThreadLocal.withInitial(() -> 0);
    private static int renderedArms;

    public static void beginFrame() { renderedArms = 0; }
    public static void noteNativeArm(HumanoidArm arm) { renderedArms |= arm == HumanoidArm.RIGHT ? 1 : 2; }

    public static void beginFirstPerson() { FIRST_PERSON.set(FIRST_PERSON.get() + 1); }
    public static void endFirstPerson() {
        int depth = FIRST_PERSON.get() - 1;
        if (depth <= 0) FIRST_PERSON.remove(); else FIRST_PERSON.set(depth);
    }
    public static boolean firstPersonPass() { return FIRST_PERSON.get() > 0; }

    public static void applyThirdPerson(PlayerModel<?> model, Player player, float partialTick) {
        applyHumanoid(model, player, partialTick);
        if (ArmedGuardClient.motion(player, partialTick) == null || firstPersonPass()) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        (right ? model.rightSleeve : model.leftSleeve).copyFrom(right ? model.rightArm : model.leftArm);
        if (ArmedGuardModule.usesTwoHands(player.getMainHandItem()))
            (right ? model.leftSleeve : model.rightSleeve).copyFrom(right ? model.leftArm : model.rightArm);
    }

    public static void applyHumanoid(HumanoidModel<?> model, Player player, float partialTick) {
        if (!firstPersonPass() && CombatClashPose.applyHumanoid(model, player, partialTick)) return;
        var motion = ArmedGuardClient.motion(player, partialTick);
        if (motion == null || firstPersonPass()) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        applyArm(right ? model.rightArm : model.leftArm, player, motion, false);
        if (ArmedGuardModule.usesTwoHands(player.getMainHandItem()))
            applyArm(right ? model.leftArm : model.rightArm, player, motion, true);
    }

    public static void applyArm(ModelPart arm, Player player, ArmedGuardMotion.Pose motion) {
        applyArm(arm, player, motion, false);
    }

    public static void applyArm(ModelPart arm, Player player, ArmedGuardMotion.Pose motion, boolean support) {
        var target = ArmedGuardStance.arm(player.getMainArm() == HumanoidArm.RIGHT, support,
                ArmedGuardModule.usesTwoHands(player.getMainHandItem()), motion.side(), motion.recoil());
        if (target == null) return;
        arm.xRot = Mth.lerp(motion.blend(), arm.xRot, target.x());
        arm.yRot = Mth.lerp(motion.blend(), arm.yRot, target.y());
        arm.zRot = Mth.lerp(motion.blend(), arm.zRot, target.z());
        var initial = arm.getInitialPose();
        arm.x = Mth.lerp(motion.blend(), arm.x, initial.x);
        arm.y = Mth.lerp(motion.blend(), arm.y, initial.y);
        arm.z = Mth.lerp(motion.blend(), arm.z, initial.z);
    }

    public static boolean applyPunchyFirstPerson(Player player, HumanoidArm arm, float partialTick,
                                                  PoseStack pose, ModelPart nativeArm) {
        Minecraft minecraft = Minecraft.getInstance();
        var camera = minecraft.gameRenderer.getMainCamera();
        if (player != minecraft.player || !minecraft.options.getCameraType().isFirstPerson()
                || camera.isDetached() || camera.getEntity() != player) return false;
        var combat = CombatClashPose.firstPerson(player, partialTick);
        if (combat != null) {
            boolean support = arm != player.getMainArm();
            if (support && !player.getOffhandItem().isEmpty()) return false;
            Matrix4f cameraRoot = new Matrix4f(pose.last().pose()).rotateZ((float) Math.PI);
            PoseStack local = new PoseStack();
            nativeArm.translateAndRotate(local);
            Matrix4f currentArm = new Matrix4f(pose.last().pose()).mul(local.last().pose());
            ArmedGuardFirstPerson.transform(pose, CombatClashPose.firstPersonArm(currentArm,
                    new Vector3f(0, 10 / 16F, 0), cameraRoot, arm == HumanoidArm.RIGHT,
                    player.getMainArm() == HumanoidArm.RIGHT, support, combat));
            return true;
        }
        var motion = ArmedGuardClient.motion(player, partialTick);
        if (motion == null) return false;
        boolean support = arm != player.getMainArm();
        if (support && !ArmedGuardModule.usesTwoHands(player.getMainHandItem())) return false;
        Matrix4f cameraRoot = new Matrix4f(pose.last().pose()).rotateZ((float) Math.PI);
        PoseStack local = new PoseStack();
        nativeArm.translateAndRotate(local);
        Matrix4f currentArm = new Matrix4f(pose.last().pose()).mul(local.last().pose());
        Matrix4f delta = ArmedGuardFirstPersonMath.armDelta(currentArm, new Vector3f(0, 10 / 16F, 0),
                cameraRoot, arm == HumanoidArm.RIGHT, player.getMainArm() == HumanoidArm.RIGHT,
                support, motion.side(), motion.recoil(), motion.blend());
        ArmedGuardFirstPerson.transform(pose, delta);
        return true;
    }

    public static boolean needsSupportHand(Player player, float partialTick) {
        if (player == null || player.isInvisible() || !player.getOffhandItem().isEmpty()) return false;
        var combat = CombatClashPose.firstPerson(player, partialTick);
        if (combat != null) return combat.usesSupportHand();
        return ArmedGuardModule.usesTwoHands(player.getMainHandItem())
                && ArmedGuardClient.motion(player, partialTick) != null;
    }

    /** Vanilla draws a held sword without a skin arm, and omits an empty offhand altogether. */
    public static void renderFallbackArms(AbstractClientPlayer player, float partialTick, PoseStack pose,
                                           MultiBufferSource buffers, int light) {
        if (player != Minecraft.getInstance().player || player.isInvisible()
                || ArmedGuardClient.motion(player, partialTick) == null && CombatClashPose.firstPerson(player, partialTick) == null
                || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;
        var combat = CombatClashPose.firstPerson(player, partialTick);
        var model = renderer.getModel();
        PartState right = PartState.capture(model.rightArm), left = PartState.capture(model.leftArm);
        PartState rightSleeve = PartState.capture(model.rightSleeve), leftSleeve = PartState.capture(model.leftSleeve);
        float attackTime = model.attackTime, swimAmount = model.swimAmount;
        boolean crouching = model.crouching;
        var rightPose = model.rightArmPose;
        var leftPose = model.leftArmPose;
        try {
            for (HumanoidArm arm : HumanoidArm.values()) {
                boolean nativeDrawn = (renderedArms & (arm == HumanoidArm.RIGHT ? 1 : 2)) != 0;
                if (!ArmedGuardStance.needsFallbackArm(nativeDrawn, arm != player.getMainArm(),
                        combat != null ? combat.usesSupportHand() && player.getOffhandItem().isEmpty()
                                : ArmedGuardModule.usesTwoHands(player.getMainHandItem()))) continue;
                pose.pushPose();
                try {
                    var motion = ArmedGuardClient.motion(player, partialTick);
                    if (motion == null && combat == null) continue;
                    Matrix4f cameraRoot = new Matrix4f(pose.last().pose());
                    pose.mulPose(ArmedGuardFirstPersonMath.nativeHand(arm == HumanoidArm.RIGHT));
                    var initial = (arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm).getInitialPose();
                    Vector3f palm = new Vector3f(initial.x / 16F, (initial.y + 10) / 16F, initial.z / 16F);
                    Matrix4f delta = combat != null
                            ? CombatClashPose.firstPersonArm(pose.last().pose(), palm, cameraRoot,
                                arm == HumanoidArm.RIGHT, player.getMainArm() == HumanoidArm.RIGHT,
                                arm != player.getMainArm(), combat)
                            : ArmedGuardFirstPersonMath.armDelta(pose.last().pose(), palm, cameraRoot,
                            arm == HumanoidArm.RIGHT, player.getMainArm() == HumanoidArm.RIGHT,
                            arm != player.getMainArm(), motion.side(), motion.recoil(), motion.blend());
                    ArmedGuardFirstPerson.transform(pose, delta);
                    if (arm == HumanoidArm.RIGHT) renderer.renderRightHand(pose, buffers, light, player);
                    else renderer.renderLeftHand(pose, buffers, light, player);
                    noteNativeArm(arm);
                } finally { pose.popPose(); }
            }
        } finally {
            right.restore(model.rightArm); left.restore(model.leftArm);
            rightSleeve.restore(model.rightSleeve); leftSleeve.restore(model.leftSleeve);
            model.attackTime = attackTime; model.swimAmount = swimAmount; model.crouching = crouching;
            model.rightArmPose = rightPose; model.leftArmPose = leftPose;
        }
    }

    private record PartState(PartPose pose, float xScale, float yScale, float zScale, boolean visible, boolean skipDraw) {
        static PartState capture(ModelPart part) {
            return new PartState(part.storePose(), part.xScale, part.yScale, part.zScale, part.visible, part.skipDraw);
        }
        void restore(ModelPart part) {
            part.loadPose(pose); part.xScale = xScale; part.yScale = yScale; part.zScale = zScale;
            part.visible = visible; part.skipDraw = skipDraw;
        }
    }

    private ArmedGuardPose() {}
}
