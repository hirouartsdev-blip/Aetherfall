package dev.arcanum.irons.client.manafamiliar;

/** Shared, deterministic idle timing for the familiar and its owner's arms. */
public final class ManaFamiliarIdleTimeline {
    public static final int WAVE_START = 15 * 20;
    public static final int PET_START = 40 * 20;
    public static final int PET_LENGTH = 180;
    public static final int PET_REPEAT = 900;

    public enum Phase { FOLLOW, WAVE, PET }

    public record Pose(Phase phase, float blend, float phaseTicks, float stroke, boolean smiling) {
        public static final Pose FOLLOW = new Pose(Phase.FOLLOW, 0, 0, 0, false);
        public boolean petting() { return phase == Phase.PET && blend > 0; }
    }

    /** A delayed snapshot may advance the idle, but an occupied hand must never enter the pet phase. */
    public static int extrapolatedClock(int authoritativeTicks, int elapsedTicks, boolean emptyHands) {
        long advanced = (long) Math.max(0, authoritativeTicks) + Math.clamp(elapsedTicks, 0, 40);
        int clock = (int) Math.min(Integer.MAX_VALUE, advanced);
        return emptyHands ? clock : Math.min(clock, PET_START - 1);
    }

    public static Pose sample(float idleTicks) {
        if (!Float.isFinite(idleTicks) || idleTicks < WAVE_START) return Pose.FOLLOW;
        if (idleTicks < WAVE_START + 100) {
            float phase = idleTicks - WAVE_START;
            return new Pose(Phase.WAVE, envelope(phase, 20, 80, 100), phase, 0, false);
        }
        if (idleTicks < PET_START) return Pose.FOLLOW;
        float phase = (idleTicks - PET_START) % PET_REPEAT;
        if (phase >= PET_LENGTH) return Pose.FOLLOW;
        float blend = envelope(phase, 30, 140, PET_LENGTH);
        float stroke = phase < 40 || phase > 140 ? 0 : (float) (0.5 + 0.5 * Math.sin((phase - 40) * 0.16));
        return new Pose(Phase.PET, blend, phase, stroke, phase >= 45 && phase < 140);
    }

    private static float envelope(float phase, float rise, float fall, float end) {
        if (phase < rise) return smooth(phase / rise);
        if (phase <= fall) return 1;
        return smooth((end - phase) / (end - fall));
    }

    private static float smooth(float value) {
        float clamped = Math.clamp(value, 0, 1);
        return clamped * clamped * (3 - 2 * clamped);
    }

    private ManaFamiliarIdleTimeline() {}
}
