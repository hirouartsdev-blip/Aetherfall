package dev.arcanum.irons.client.armedguard;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Camera-space grip targets. Rotating about the camera would also orbit the native hand translation off screen. */
public final class ArmedGuardFirstPersonMath {
    private static final float DEG = (float) Math.PI / 180;

    public static Vector3f grip(boolean mainRight, boolean support, float side, float recoil) {
        float hand = mainRight ? 1 : -1;
        return new Vector3f(hand * (.09F + .045F * side - (support ? .075F : 0)),
                -.36F - .02F * recoil - (support ? .055F : 0), -1.05F + .06F * recoil + (support ? .015F : 0));
    }

    public static Vector3f blade(boolean mainRight, float side, float recoil) {
        return new Vector3f((mainRight ? 1 : -1) * (.08F + .16F * side), 1, -.12F - .12F * recoil).normalize();
    }

    /** The complete native empty-hand transform, copied from ItemInHandRenderer.renderPlayerArm at rest. */
    public static Matrix4f nativeHand(boolean right) {
        float side = right ? 1 : -1;
        return new Matrix4f().translate(side * .64000005F, -.6F, -.71999997F)
                .rotateY(side * 45 * DEG).translate(-side, 3.6F, 3.5F)
                .rotateZ(side * 120 * DEG).rotateX(200 * DEG)
                .rotateY(-side * 135 * DEG).translate(side * 5.6F, 0, 0);
    }

    public static Matrix4f weaponDelta(Matrix4f currentModel, Matrix4f camera, boolean right,
                                        float side, float recoil, float blend) {
        Vector3f from = currentModel.transformPosition(ArmedGuardWristMath.spriteGrip());
        Vector3f to = camera.transformPosition(grip(right, false, side, recoil));
        Quaternionf source = frame(currentModel.transformDirection(new Vector3f(1, 1, 0)).normalize(),
                currentModel.transformDirection(new Vector3f(0, 0, 1)).normalize());
        Quaternionf target = frame(camera.transformDirection(blade(right, side, recoil)).normalize(),
                camera.transformDirection(new Vector3f(right ? 1 : -1, 0, 0)).normalize());
        Quaternionf rotation = new Quaternionf().slerp(target.mul(source.conjugate()), blend).normalize();
        return delta(from, to, rotation, blend);
    }

    public static Matrix4f armDelta(Matrix4f currentArm, Vector3f palm, Matrix4f camera,
            boolean right, boolean mainRight, boolean support, float side, float recoil, float blend) {
        Vector3f from = currentArm.transformPosition(new Vector3f(palm));
        Vector3f to = camera.transformPosition(grip(mainRight, support, side, recoil));
        Vector3f shoulder = camera.transformPosition(new Vector3f(right ? .55F : -.55F, -.86F, -.48F));
        Vector3f source = currentArm.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Vector3f target = new Vector3f(to).sub(shoulder).normalize();
        Quaternionf rotation = new Quaternionf().rotationTo(source, target);
        rotation = new Quaternionf().slerp(rotation, blend).normalize();
        return delta(from, to, rotation, blend);
    }

    private static Matrix4f delta(Vector3f from, Vector3f to, Quaternionf rotation, float blend) {
        Vector3f target = new Vector3f(from).lerp(to, blend);
        return new Matrix4f().translation(target).rotate(rotation).translate(-from.x, -from.y, -from.z);
    }

    private static Quaternionf frame(Vector3f blade, Vector3f normal) {
        normal.sub(new Vector3f(blade).mul(normal.dot(blade))).normalize();
        return new Matrix3f().setColumn(0, new Vector3f(blade).cross(normal).normalize())
                .setColumn(1, blade).setColumn(2, normal).getNormalizedRotation(new Quaternionf());
    }

    private ArmedGuardFirstPersonMath() {}
}
