package dev.arcanum.irons.client.armedguard;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Uses the real vanilla/Whimscape display conventions and injected animator offsets, without a game bootstrap. */
public final class ArmedGuardWristAcceptance {
    private static int checks;
    private static final float DEG = (float) Math.PI / 180;

    public static void main(String[] args) {
        for (boolean right : new boolean[] {true, false}) {
            for (boolean whimscape : new boolean[] {true, false}) {
                for (int serial = 0; serial < 4; serial++) {
                    for (int quarterTick = 0; quarterTick <= 40; quarterTick++) {
                        var motion = ArmedGuardMotion.sample(serial, quarterTick / 4F, 10);
                        var arm = ArmedGuardStance.arm(right, false, true, motion.side(), motion.recoil());
                        // The player renderer includes negative X/Y scale; camera yaw/pitch must not alter the chest-relative guard.
                        Matrix4f chest = new Matrix4f().translate(.25F, -1.4F, -3).rotateY(.73F).rotateX(-.14F).scale(-.9375F, -.9375F, .9375F);
                        Matrix4f item = new Matrix4f(chest).translate((right ? -5 : 5) / 16F, 2 / 16F, 0)
                                .rotateZ(arm.z()).rotateY(arm.y()).rotateX(arm.x())
                                .rotateX(-90 * DEG).rotateY(180 * DEG)
                                .translate((right ? 1 : -1) / 16F, .125F, -.625F);
                        // A nonzero PlayerAnimator held-item stance must already be present when the wrist is corrected.
                        item.rotateZ(.23F).rotateY(-.11F).translate(.015F, -.01F, .025F);
                        applyRealDisplay(item, right, whimscape);
                        item.translate(-.5F, -.5F, -.5F);
                        Vector3f hiltBefore = item.transformPosition(ArmedGuardWristMath.spriteGrip());
                        Quaternionf correction = ArmedGuardWristMath.rotation(item, chest, right,
                                motion.side(), motion.recoil(), 1);
                        Matrix4f result = ArmedGuardWristMath.aroundGrip(item, correction);
                        Vector3f hiltAfter = result.transformPosition(ArmedGuardWristMath.spriteGrip());
                        expect(hiltBefore.distance(hiltAfter) < .000002F,
                                "final wrist correction preserves the measured sword hilt after display and animator transforms");
                        Vector3f blade = result.transformDirection(new Vector3f(1, 1, 0)).normalize();
                        Vector3f target = chest.transformDirection(ArmedGuardWristMath.desiredBlade(right,
                                motion.side(), motion.recoil())).normalize();
                        expect(blade.dot(target) > .99999F,
                                "the blade is chest-up independently of the forearm, active pack display and handedness");
                        Vector3f normal = result.transformDirection(new Vector3f(0, 0, 1)).normalize();
                        Vector3f lateral = chest.transformDirection(new Vector3f(right ? 1 : -1, 0, 0)).normalize();
                        lateral.sub(new Vector3f(target).mul(lateral.dot(target))).normalize();
                        expect(normal.dot(lateral) > .99999F, "the broad blade faces point left/right, mirrored with the wielding hand");
                        Vector3f front = chest.transformDirection(new Vector3f(0, 0, -1)).normalize();
                        expect(Math.abs(normal.dot(front)) < .07F, "the cutting plane runs forward/back rather than showing its broad face to the opponent");
                        Vector3f arbitrary = new Vector3f(.1F, .8F, .4F);
                        float beforeLength = item.transformPosition(new Vector3f(arbitrary)).distance(hiltBefore);
                        float afterLength = result.transformPosition(new Vector3f(arbitrary)).distance(hiltAfter);
                        expect(Math.abs(beforeLength - afterLength) < .000002F,
                                "the articulation is rigid and cannot rescale the authored sword");
                        var zero = ArmedGuardWristMath.aroundGrip(item, ArmedGuardWristMath.rotation(item, chest, right,
                                motion.side(), motion.recoil(), 0));
                        expect(zero.equals(item, .000002F), "zero guard blend preserves the original draw");
                    }
                }
            }
        }
        Vector3f neutral = ArmedGuardWristMath.desiredBlade(true, -1, 0);
        Vector3f alternate = ArmedGuardWristMath.desiredBlade(true, 1, 0);
        expect(neutral.angle(alternate) > .30F, "confirmed alternating parries visibly turn the blade at its hilt");
        Vector3f hit = ArmedGuardWristMath.desiredBlade(true, -1, 1);
        expect(neutral.angle(hit) > .11F, "a confirmed hit gives the blade visible recoil as the two hands recoil together");
        System.out.println("ARCANUM_ARMED_GUARD_WRIST PASS checks=" + checks + " hiltFixed=true displayAppliedOnce=true chestUp=true");
    }

    private static void applyRealDisplay(Matrix4f matrix, boolean right, boolean whimscape) {
        float side = right ? 1 : -1;
        // ItemTransform applies the chosen left transform and then negates its Y/Z rotation.
        float y = whimscape ? 90 : -90;
        float z = whimscape ? 35 : 55;
        matrix.translate(0, whimscape ? .25F : .1875F, whimscape ? .03125F : .0625F)
                .rotate(new Quaternionf().rotationXYZ(0, y * DEG, z * DEG)).scale(.85F);
    }

    private static void expect(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }
    private ArmedGuardWristAcceptance() {}
}
