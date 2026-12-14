package dev.arcanum.irons.client.armedguard;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Projection and grip regressions based on the actual native sword/skin-arm matrices. No game bootstrap. */
public final class ArmedGuardFirstPersonAcceptance {
    private static final float DEG = (float) Math.PI / 180;
    private static int checks;

    public static void main(String[] args) {
        for (boolean right : new boolean[] {true, false}) {
            for (int serial = 0; serial < 4; serial++) {
                for (int quarterTick = 0; quarterTick <= 40; quarterTick++) {
                    var motion = ArmedGuardMotion.sample(serial, quarterTick / 4F, 10);
                    float hand = right ? 1 : -1;
                    Matrix4f camera = new Matrix4f();
                    Matrix4f nativeWeapon = new Matrix4f().translate(hand * .56F, -.52F, -.72F)
                            .translate(hand * 1.13F / 16, 3.2F / 16, 1.13F / 16)
                            .rotate(new Quaternionf().rotationXYZ(0, -90 * DEG, 25 * DEG)).scale(.68F)
                            .translate(-.5F, -.5F, -.5F);
                    Matrix4f weapon = ArmedGuardFirstPersonMath.weaponDelta(nativeWeapon, camera, right,
                            motion.side(), motion.recoil(), 1).mul(nativeWeapon);
                    Vector3f grip = weapon.transformPosition(ArmedGuardWristMath.spriteGrip());
                    Vector3f expected = ArmedGuardFirstPersonMath.grip(right, false, motion.side(), motion.recoil());
                    expect(grip.distance(expected) < .000002F, "the native sword hilt reaches the visible guard grip after its display");
                    expect(weapon.transformDirection(new Vector3f(1, 1, 0)).normalize().dot(
                            ArmedGuardFirstPersonMath.blade(right, motion.side(), motion.recoil())) > .99999F,
                            "the existing sword blade points up in camera space");
                    Vector3f face = weapon.transformDirection(new Vector3f(0, 0, 1)).normalize();
                    expect(face.dot(new Vector3f(hand, 0, 0)) > .97F,
                            "the broad blade faces point sideways in first person, mirrored for the main hand");
                    expect(Math.abs(face.z) < .07F,
                            "the sword cutting plane points toward the player and enemy instead of showing a flat front face");
                    Matrix4f punchyWeapon = new Matrix4f().rotateZ((float) Math.PI)
                            .translate(hand * .31F, -.2F, -.6F)
                            .translate(0, .25F, .03125F)
                            .rotate(new Quaternionf().rotationXYZ(0, 90 * DEG, 35 * DEG)).scale(.85F)
                            .translate(-.5F, -.5F, -.5F);
                    punchyWeapon = ArmedGuardFirstPersonMath.weaponDelta(punchyWeapon, camera, right,
                            motion.side(), motion.recoil(), 1).mul(punchyWeapon);
                    expect(punchyWeapon.transformPosition(ArmedGuardWristMath.spriteGrip()).distance(expected) < .000002F,
                            "Punchy's real third-person sword display inside its first-person draw reaches the same hilt");
                    for (float fov : new float[] {70, 98}) {
                        for (float x : new float[] {0, 1}) for (float y : new float[] {0, 1})
                            for (float z : new float[] {.46875F, .53125F})
                                expect(inView(weapon.transformPosition(new Vector3f(x, y, z)), fov),
                                        "the entire native 16px sword stays inside the 70/98 degree view, rather than orbiting off screen");
                        for (float x : new float[] {0, 1}) for (float y : new float[] {0, 1})
                            for (float z : new float[] {.46875F, .53125F})
                                expect(inView(punchyWeapon.transformPosition(new Vector3f(x, y, z)), fov),
                                        "the real Punchy third-person display remains visible in the first-person view");
                    }
                    for (boolean support : new boolean[] {false, true}) {
                        boolean actualRight = support != right;
                        float side = actualRight ? 1 : -1;
                        Matrix4f nativeArm = ArmedGuardFirstPersonMath.nativeHand(actualRight);
                        Vector3f palm = new Vector3f(-side * 5 / 16, 12 / 16F, 0);
                        Matrix4f arm = ArmedGuardFirstPersonMath.armDelta(nativeArm, palm, camera, actualRight,
                                right, support, motion.side(), motion.recoil(), 1).mul(nativeArm);
                        Vector3f goal = ArmedGuardFirstPersonMath.grip(right, support, motion.side(), motion.recoil());
                        expect(arm.transformPosition(new Vector3f(palm)).distance(goal) < .000002F,
                                "each original skin palm meets the same native sword grip");
                        expect(goal.distance(grip) < .10F, "the support palm stays within the hilt rather than beside the weapon");
                        for (float fov : new float[] {70, 98}) {
                            for (float x : new float[] {-.125F, .125F}) for (float y : new float[] {-.0625F, 0})
                                for (float z : new float[] {-.125F, .125F})
                                    expect(inView(arm.transformPosition(new Vector3f(palm).add(x, y, z)), fov),
                                            "both original hands remain in frame at the hilt");
                        }
                        Matrix4f inverted = new Matrix4f().rotateZ((float) Math.PI);
                        Matrix4f nativeLocal = new Matrix4f(inverted).mul(nativeArm);
                        Matrix4f punchyCurrent = new Matrix4f(inverted).mul(nativeLocal);
                        Matrix4f punchy = ArmedGuardFirstPersonMath.armDelta(punchyCurrent, palm,
                                new Matrix4f(inverted).rotateZ((float) Math.PI), actualRight, right,
                                support, motion.side(), motion.recoil(), 1).mul(punchyCurrent);
                        expect(punchy.transformPosition(new Vector3f(palm)).distance(goal) < .000002F,
                                "Punchy's inverted basis meets the same camera-space grip without drawing another arm");
                        var zero = ArmedGuardFirstPersonMath.armDelta(nativeArm, palm, camera,
                                actualRight, right, support, motion.side(), motion.recoil(), 0).mul(nativeArm);
                        expect(zero.equals(nativeArm, .000002F), "zero guard blend preserves the original arm draw");
                    }
                }
            }
        }
        System.out.println("ARCANUM_ARMED_GUARD_FIRST_PERSON PASS checks=" + checks
                + " nativeSwordVisible=true nativePalmsAtHilt=true fov70=true fov98=true mirrored=true punchyBasis=true");
    }

    private static boolean inView(Vector3f point, float fov) {
        float vertical = (float) Math.tan(fov * DEG / 2);
        return point.z < -.05F && Math.abs(point.y / -point.z) < vertical
                && Math.abs(point.x / -point.z) < vertical * 16 / 9;
    }

    private static void expect(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }
    private ArmedGuardFirstPersonAcceptance() {}
}
