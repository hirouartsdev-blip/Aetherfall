package dev.arcanum.irons.client.armedguard;

/** Guard articulation independent of Minecraft's renderer, in radians and model-space units. */
public final class ArmedGuardStance {
    public record Arm(float x, float y, float z) {}
    public record View(float x, float y, float z, float pitch, float yaw, float roll) {}

    public static Arm arm(boolean mainRight, boolean support, boolean twoHands, float side, float recoil) {
        float hand = mainRight ? 1 : -1;
        if (support) {
            if (!twoHands) return null;
            return new Arm(-1.10F - .08F * recoil, hand * (.55F + .06F * side),
                    hand * (.35F + .10F * side));
        }
        return twoHands
                ? new Arm(-1.25F - .10F * recoil, hand * (-.40F + .06F * side),
                    hand * (-.30F + .10F * side))
                : new Arm(-1.15F - .12F * recoil, hand * (-.34F + .08F * side),
                    hand * (-.18F + .12F * side));
    }

    public static View view(boolean mainRight, boolean support, boolean twoHands, float side, float recoil) {
        float hand = mainRight ? 1 : -1;
        if (support) {
            if (!twoHands) return null;
            return new View(hand * .28F, .18F + .035F * recoil, -.12F,
                    -50 - 5 * recoil, hand * 32, -hand * (28 - 8 * side));
        }
        return twoHands
                ? new View(-hand * .20F, .26F + .04F * recoil, -.20F,
                    -38 - 6 * recoil, -hand * 26, hand * (18 + 10 * side))
                : new View(-hand * .16F, .22F + .04F * recoil, -.18F,
                    -30 - 6 * recoil, -hand * 22, hand * (24 + 12 * side));
    }

    /** Punchy rotates its draw stack 180 degrees about Z before drawing the native arms. */
    public static View inPunchyBasis(View cameraSpace) {
        return new View(-cameraSpace.x(), -cameraSpace.y(), cameraSpace.z(),
                -cameraSpace.pitch(), -cameraSpace.yaw(), cameraSpace.roll());
    }

    /** Per-frame native arm ownership; every existing arm can be drawn at most once. */
    public static boolean needsFallbackArm(boolean nativeAlreadyDrawn, boolean isSupport, boolean twoHands) {
        return !nativeAlreadyDrawn && (!isSupport || twoHands);
    }

    private ArmedGuardStance() {}
}
