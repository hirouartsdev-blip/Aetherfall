package dev.arcanum.irons.client.armedguard;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import dev.arcanum.irons.client.combatclash.CombatClashPose;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.HashSet;
import java.util.Set;

/** A scoped bridge between the chest layer and the final, already transformed native item draw. */
public final class ArmedGuardWrist {
    private static final ThreadLocal<Scope> ACTIVE = new ThreadLocal<>();
    private static final boolean TRACE = Boolean.getBoolean("arcanum.combatClash.traceWrist");
    private static final Set<String> TRACED = new HashSet<>();

    public static Scope begin(LivingEntity entity, ItemStack stack, HumanoidArm arm, PoseStack pose) {
        Scope previous = ACTIVE.get();
        Scope scope = new Scope(previous, null, stack, null, null, null);
        if (arm == entity.getMainArm() && !ArmedGuardPose.firstPersonPass()) {
            float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            var combat = CombatClashPose.sample(entity, partial, true);
            var motion = entity instanceof Player player ? ArmedGuardClient.motion(player, partial) : null;
            if (motion != null || combat != null) scope = new Scope(previous, entity, stack,
                    new Matrix4f(pose.last().pose()), motion, combat);
        }
        ACTIVE.set(scope);
        return scope;
    }

    /** Called after ItemRenderer applied the effective pack/model display exactly once. */
    public static void apply(ItemStack stack, ItemDisplayContext context, PoseStack pose, BakedModel model) {
        Scope scope = ACTIVE.get();
        if (scope == null || scope.entity == null) return;
        if (scope.stack != stack || context.firstPerson()
                || (context != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && context != ItemDisplayContext.THIRD_PERSON_LEFT_HAND)
                || model.isCustomRenderer() || model.isGui3d()) {
            trace(scope, stack, context, pose, model, "native-fallback");
            return;
        }
        // Three-dimensional/custom blades retain their own authored grip; do not invent a sprite hilt for them.
        var rotation = scope.combat != null
                ? CombatClashPose.thirdPersonWeapon(pose.last().pose(), scope.chest,
                    scope.entity.getMainArm() == HumanoidArm.RIGHT, scope.combat)
                : ArmedGuardWristMath.rotation(pose.last().pose(), scope.chest,
                    scope.entity.getMainArm() == HumanoidArm.RIGHT, scope.motion.side(), scope.motion.recoil(), scope.motion.blend());
        pose.last().pose().set(ArmedGuardWristMath.aroundGrip(pose.last().pose(), rotation));
        if (scope.combat != null) CombatClashPose.applyThirdPersonGrip(pose.last().pose(), scope.chest,
                scope.entity.getMainArm() == HumanoidArm.RIGHT, scope.combat);
        pose.last().normal().set(new Matrix3f().rotation(rotation).mul(pose.last().normal()));
        trace(scope, stack, context, pose, model, "oriented");
    }

    /** Measure the matrix actually consumed by native quad rendering, after other item-render hooks. */
    public static void traceDraw(ItemStack stack, PoseStack pose, BakedModel model) {
        if (!TRACE) return;
        Scope scope = ACTIVE.get();
        if (scope == null || scope.entity == null || scope.stack != stack || ArmedGuardPose.firstPersonPass()) return;
        trace(scope, stack, scope.entity.getMainArm() == HumanoidArm.RIGHT
                ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                pose, model, "native-quad-draw");
    }

    /** Opt-in real-render measurements for editor parity; bounded and disabled in ordinary play. */
    private static void trace(Scope scope, ItemStack stack, ItemDisplayContext context, PoseStack pose,
            BakedModel model, String outcome) {
        if (!TRACE || scope.combat == null || scope.combat.blend() < .999F || TRACED.size() >= 128) return;
        int interval = scope.combat.kind() == CombatClashPose.Kind.LOCK
                ? scope.combat.time() < 10 ? 0 : scope.combat.time() < 30 ? 1 : 2 : 0;
        String key = scope.entity.getUUID() + ":" + scope.combat.kind() + ":" + context + ":" + outcome + ":" + interval;
        if (!TRACED.add(key)) return;
        Vector3f blade = pose.last().pose().transformDirection(new Vector3f(1, 1, 0)).normalize();
        Vector3f localBlade = new Matrix4f(scope.chest).invert().transformDirection(new Vector3f(blade)).normalize();
        Vector3f grip = pose.last().pose().transformPosition(ArmedGuardWristMath.spriteGrip());
        Vector3f localGrip = new Matrix4f(scope.chest).invert().transformPosition(new Vector3f(grip)).mul(16);
        System.getLogger("ArcanumCombatClashWrist").log(System.Logger.Level.INFO,
                "entity=" + scope.entity.getType() + "/" + scope.entity.getId() + " kind=" + scope.combat.kind()
                + " item=" + stack.getItem() + " outcome=" + outcome + " sameStack=" + (scope.stack == stack)
                + " context=" + context + " model=" + model.getClass().getName()
                + " gui3d=" + model.isGui3d() + " custom=" + model.isCustomRenderer()
                + " phaseTicks=" + scope.combat.time() + " bladeInBody=" + localBlade + " bladeInView=" + blade
                + " gripInBodyPixels=" + localGrip + " gripInView=" + grip
                + " rootRotationScale=" + new Matrix3f(scope.chest));
    }

    public static final class Scope implements AutoCloseable {
        private final Scope previous;
        private final LivingEntity entity;
        private final ItemStack stack;
        private final Matrix4f chest;
        private final ArmedGuardMotion.Pose motion;
        private final CombatClashPose.Sample combat;
        private Scope(Scope previous, LivingEntity entity, ItemStack stack, Matrix4f chest, ArmedGuardMotion.Pose motion,
                CombatClashPose.Sample combat) {
            this.previous = previous; this.entity = entity; this.stack = stack; this.chest = chest; this.motion = motion;
            this.combat = combat;
        }
        @Override public void close() { if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous); }
    }

    private ArmedGuardWrist() {}
}
