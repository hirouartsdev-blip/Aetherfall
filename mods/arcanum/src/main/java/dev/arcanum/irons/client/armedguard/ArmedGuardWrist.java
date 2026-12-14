package dev.arcanum.irons.client.armedguard;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** A scoped bridge between the chest layer and the final, already transformed native item draw. */
public final class ArmedGuardWrist {
    private static final ThreadLocal<Scope> ACTIVE = new ThreadLocal<>();

    public static Scope begin(LivingEntity entity, ItemStack stack, HumanoidArm arm, PoseStack pose) {
        Scope previous = ACTIVE.get();
        Scope scope = new Scope(previous, null, stack, null, null);
        if (entity instanceof Player player && arm == player.getMainArm() && !ArmedGuardPose.firstPersonPass()) {
            float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            var motion = ArmedGuardClient.motion(player, partial);
            if (motion != null) scope = new Scope(previous, player, stack, new Matrix4f(pose.last().pose()), motion);
        }
        ACTIVE.set(scope);
        return scope;
    }

    /** Called after ItemRenderer applied the effective pack/model display exactly once. */
    public static void apply(ItemStack stack, ItemDisplayContext context, PoseStack pose, BakedModel model) {
        Scope scope = ACTIVE.get();
        if (scope == null || scope.player == null || scope.stack != stack || context.firstPerson()
                || (context != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && context != ItemDisplayContext.THIRD_PERSON_LEFT_HAND)
                || model.isCustomRenderer() || model.isGui3d()) return;
        // Three-dimensional/custom blades retain their own authored grip; do not invent a sprite hilt for them.
        var rotation = ArmedGuardWristMath.rotation(pose.last().pose(), scope.chest,
                scope.player.getMainArm() == HumanoidArm.RIGHT, scope.motion.side(), scope.motion.recoil(), scope.motion.blend());
        pose.last().pose().set(ArmedGuardWristMath.aroundGrip(pose.last().pose(), rotation));
        pose.last().normal().set(new Matrix3f().rotation(rotation).mul(pose.last().normal()));
    }

    public static final class Scope implements AutoCloseable {
        private final Scope previous;
        private final Player player;
        private final ItemStack stack;
        private final Matrix4f chest;
        private final ArmedGuardMotion.Pose motion;
        private Scope(Scope previous, Player player, ItemStack stack, Matrix4f chest, ArmedGuardMotion.Pose motion) {
            this.previous = previous; this.player = player; this.stack = stack; this.chest = chest; this.motion = motion;
        }
        @Override public void close() { if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous); }
    }

    private ArmedGuardWrist() {}
}
