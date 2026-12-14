package dev.arcanum.irons.client.armedguard;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import dev.arcanum.irons.client.combatclash.CombatClashPose;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Moves the one existing native item draw after its authored display, with no replacement sword/body render. */
public final class ArmedGuardFirstPerson {
    private static final ThreadLocal<Scope> ACTIVE = new ThreadLocal<>();

    public static Scope beginWeapon(Player player, float partialTick, PoseStack pose, boolean punchyBasis) {
        Scope previous = ACTIVE.get();
        var motion = ArmedGuardClient.motion(player, partialTick);
        Matrix4f camera = new Matrix4f(pose.last().pose());
        if (punchyBasis) camera.rotateZ((float) Math.PI);
        Scope scope = new Scope(previous, player, camera, motion, punchyBasis, CombatClashPose.firstPerson(player, partialTick));
        ACTIVE.set(scope);
        return scope;
    }

    public static void applyWeapon(ItemStack stack, ItemDisplayContext context, PoseStack pose, BakedModel model) {
        Scope scope = ACTIVE.get();
        if (scope == null || scope.motion == null && scope.combat == null || !isNativeHandContext(context, scope.punchy) || model.isGui3d()
                || model.isCustomRenderer() || !ItemStack.isSameItemSameComponents(stack, scope.player.getMainHandItem())
                || !Minecraft.getInstance().options.getCameraType().isFirstPerson()) return;
        Matrix4f delta = scope.combat != null
                ? CombatClashPose.firstPersonWeapon(pose.last().pose(), scope.camera,
                    scope.player.getMainArm() == HumanoidArm.RIGHT, scope.combat)
                : ArmedGuardFirstPersonMath.weaponDelta(pose.last().pose(), scope.camera,
                scope.player.getMainArm() == HumanoidArm.RIGHT, scope.motion.side(), scope.motion.recoil(), scope.motion.blend());
        transform(pose, delta);
    }

    public static void transform(PoseStack pose, Matrix4f delta) {
        pose.last().pose().set(new Matrix4f(delta).mul(pose.last().pose()));
        pose.last().normal().set(new Matrix3f(delta).mul(pose.last().normal()));
    }

    private static boolean isNativeHandContext(ItemDisplayContext context, boolean punchy) {
        // Punchy deliberately renders ordinary swords with a third-person item display in its native FP pass.
        return context.firstPerson() || punchy && (context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND);
    }

    public static final class Scope implements AutoCloseable {
        private final Scope previous;
        private final Player player;
        private final Matrix4f camera;
        private final ArmedGuardMotion.Pose motion;
        private final boolean punchy;
        private final CombatClashPose.Sample combat;
        private Scope(Scope previous, Player player, Matrix4f camera, ArmedGuardMotion.Pose motion, boolean punchy,
                CombatClashPose.Sample combat) {
            this.previous = previous; this.player = player; this.camera = camera; this.motion = motion;
            this.punchy = punchy; this.combat = combat;
        }
        @Override public void close() { if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous); }
    }

    private ArmedGuardFirstPerson() {}
}
