package dev.arcanum.irons.client.armedguard;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Final wrist articulation, after the active item display and all arm-animation transforms. */
public final class ArmedGuardWristMath {
    // Native 16px diagonal sword: the measured grip is pixel (3.5,12.5), with PNG Y inverted.
    public static Vector3f spriteGrip() { return new Vector3f(3.5F / 16, 3.5F / 16, .5F); }

    public static Vector3f desiredBlade(boolean mainRight, float side, float recoil) {
        return new Vector3f((mainRight ? 1 : -1) * (.08F + .16F * side), -1, -.12F - .12F * recoil).normalize();
    }

    /** Returns a camera-space rigid rotation; translating around the measured hilt cannot make it orbit. */
    public static Quaternionf rotation(Matrix4f model, Matrix4f chest, boolean mainRight,
                                        float side, float recoil, float blend) {
        Vector3f currentBlade = model.transformDirection(new Vector3f(1, 1, 0)).normalize();
        Vector3f currentNormal = model.transformDirection(new Vector3f(0, 0, 1)).normalize();
        Vector3f targetBlade = chest.transformDirection(desiredBlade(mainRight, side, recoil)).normalize();
        // Broad faces point sideways; the cutting plane runs between the player and the opponent.
        Vector3f targetNormal = chest.transformDirection(new Vector3f(mainRight ? 1 : -1, 0, 0)).normalize();
        Quaternionf current = frame(currentBlade, currentNormal);
        Quaternionf target = frame(targetBlade, targetNormal);
        return new Quaternionf().slerp(target.mul(current.conjugate()), Math.clamp(blend, 0, 1)).normalize();
    }

    public static Matrix4f aroundGrip(Matrix4f model, Quaternionf rotation) {
        Vector3f pivot = model.transformPosition(spriteGrip());
        return new Matrix4f().translation(pivot).rotate(rotation).translate(-pivot.x, -pivot.y, -pivot.z).mul(model);
    }

    private static Quaternionf frame(Vector3f blade, Vector3f normal) {
        normal.sub(new Vector3f(blade).mul(normal.dot(blade))).normalize();
        Vector3f right = new Vector3f(blade).cross(normal).normalize();
        return new Matrix3f().setColumn(0, right).setColumn(1, blade).setColumn(2, normal)
                .getNormalizedRotation(new Quaternionf());
    }

    private ArmedGuardWristMath() {}
}
