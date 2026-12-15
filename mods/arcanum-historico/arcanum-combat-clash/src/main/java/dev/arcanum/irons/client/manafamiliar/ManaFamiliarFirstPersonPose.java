package dev.arcanum.irons.client.manafamiliar;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Reuses the player's skin and native hand renderer while both empty hands perform the pet idle. */
public final class ManaFamiliarFirstPersonPose {
    /** The hand event and optional hand renderers must agree before either claims the two arms. */
    public static boolean ownsPetHands(float partialTick) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null) return false;
        var camera = minecraft.gameRenderer.getMainCamera();
        var idle = ManaFamiliarVisuals.idlePose(player.getUUID(), partialTick);
        return ManaFamiliarHandRenderPolicy.ownsPetHands(new ManaFamiliarHandRenderPolicy.Context(
                player.isAlive() && !player.isInvisible(),
                player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty(),
                !player.isUsingItem() && !player.swinging,
                minecraft.screen == null,
                minecraft.options.getCameraType().isFirstPerson(),
                !camera.isDetached() && camera.getEntity() == player,
                minecraft.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer,
                idle.petting(), idle.blend()));
    }

    static void render(RenderHandEvent event) {
        if (!ownsPetHands(event.getPartialTick())) return;
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        var idle = ManaFamiliarVisuals.idlePose(player.getUUID(), event.getPartialTick());
        var playerRenderer = (PlayerRenderer) minecraft.getEntityRenderDispatcher().getRenderer(player);
        event.setCanceled(true);
        if (event.getHand() == InteractionHand.OFF_HAND) return;
        var arms = ManaFamiliarPlayerPose.sample(idle);
        var model = playerRenderer.getModel();
        PartState[] saved = {PartState.capture(model.rightArm), PartState.capture(model.leftArm),
                PartState.capture(model.rightSleeve), PartState.capture(model.leftSleeve)};
        float attackTime = model.attackTime, swimAmount = model.swimAmount;
        boolean crouching = model.crouching;
        var rightArmPose = model.rightArmPose;
        var leftArmPose = model.leftArmPose;
        boolean previous = ManaFamiliarPlayerPose.beginFirstPerson();
        try {
            draw(event, playerRenderer, HumanoidArm.RIGHT, arms.right(), arms.blend(), player.getEyeHeight());
            draw(event, playerRenderer, HumanoidArm.LEFT, arms.left(), arms.blend(), player.getEyeHeight());
        } finally {
            ManaFamiliarPlayerPose.endFirstPerson(previous);
            for (var state : saved) state.restore();
            model.attackTime = attackTime;
            model.swimAmount = swimAmount;
            model.crouching = crouching;
            model.rightArmPose = rightArmPose;
            model.leftArmPose = leftArmPose;
        }
    }

    /** loadPose resets scale, so restore scale and visibility as well as the arm's native pose. */
    private record PartState(ModelPart part, PartPose pose, float xScale, float yScale, float zScale,
                             boolean visible, boolean skipDraw) {
        static PartState capture(ModelPart part) {
            return new PartState(part, part.storePose(), part.xScale, part.yScale, part.zScale,
                    part.visible, part.skipDraw);
        }

        void restore() {
            part.loadPose(pose);
            part.xScale = xScale;
            part.yScale = yScale;
            part.zScale = zScale;
            part.visible = visible;
            part.skipDraw = skipDraw;
        }
    }

    private static void draw(RenderHandEvent event, PlayerRenderer renderer, HumanoidArm arm,
                             ManaFamiliarPlayerPose.Arm rotation, float blend, float eyeHeight) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        boolean right = arm == HumanoidArm.RIGHT;
        ModelPart bone = right ? renderer.getModel().rightArm : renderer.getModel().leftArm;
        Matrix4f nativeHand = nativeHand(right, player.getMainArm() == arm ? event.getEquipProgress() : 1);
        float px = bone.x / 16, py = bone.y / 16, pz = bone.z / 16;
        float bodyYaw = Mth.rotLerp(event.getPartialTick(), player.yBodyRotO, player.yBodyRot);
        var camera = ManaFamiliarPlayerPose.camera(bodyYaw, player.getViewYRot(event.getPartialTick()), event.getInterpolatedPitch());
        Matrix4f petHand = new Matrix4f().rotateX(camera.pitch()).rotateY(camera.yaw())
                .translate(0, 1.501F - eyeHeight, 0).scale(-1, -1, 1)
                .translate(px, py, pz).rotateZYX(rotation.z(), rotation.y(), rotation.x()).translate(-px, -py, -pz);
        Vector3f translation = nativeHand.getTranslation(new Vector3f()).lerp(petHand.getTranslation(new Vector3f()), blend);
        Quaternionf orientation = nativeHand.getNormalizedRotation(new Quaternionf())
                .slerp(petHand.getNormalizedRotation(new Quaternionf()), blend);
        PoseStack stack = event.getPoseStack();
        stack.pushPose();
        try {
            stack.translate(translation.x, translation.y, translation.z);
            stack.mulPose(orientation);
            if (right) renderer.renderRightHand(stack, event.getMultiBufferSource(), event.getPackedLight(), player);
            else renderer.renderLeftHand(stack, event.getMultiBufferSource(), event.getPackedLight(), player);
        } finally {
            stack.popPose();
        }
    }

    /** Vanilla empty-hand transform at zero swing; the left hand starts below view before rising. */
    private static Matrix4f nativeHand(boolean right, float equip) {
        float side = right ? 1 : -1;
        float radians = Mth.DEG_TO_RAD;
        return new Matrix4f().translate(side * 0.64000005F, -0.6F - equip * 0.6F, -0.71999997F)
                .rotateY(side * 45 * radians).translate(-side, 3.6F, 3.5F)
                .rotateZ(side * 120 * radians).rotateX(200 * radians)
                .rotateY(-side * 135 * radians).translate(side * 5.6F, 0, 0);
    }

    private ManaFamiliarFirstPersonPose() {}
}
