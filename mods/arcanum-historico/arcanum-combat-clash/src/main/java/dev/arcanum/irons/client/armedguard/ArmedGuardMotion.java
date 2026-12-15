package dev.arcanum.irons.client.armedguard;

/** Pure animation sampling: alternate the wrist on actual confirmed blocks, not on input clicks. */
public final class ArmedGuardMotion {
    public static final float RAISE_TICKS = 4;
    public static final float PARRY_TICKS = 6;
    public static final float RECOIL_TICKS = 10;
    public record Pose(float blend, float side, float recoil) {}

    public static Pose sample(int blockSerial, float ticksSinceBlock, float ticksSinceRaised) {
        float raised = smooth(Math.clamp(ticksSinceRaised / RAISE_TICKS, 0, 1));
        float side = (blockSerial & 1) == 0 ? -1 : 1;
        if (blockSerial > 0 && ticksSinceBlock < PARRY_TICKS) {
            side *= 2 * smooth(Math.clamp(ticksSinceBlock / PARRY_TICKS, 0, 1)) - 1;
        }
        float recoil = blockSerial > 0 ? Math.max(0, 1 - ticksSinceBlock / RECOIL_TICKS) : 0;
        return new Pose(raised, side, recoil * recoil);
    }

    private static float smooth(float value) { return value * value * (3 - 2 * value); }
    private ArmedGuardMotion() {}
}
