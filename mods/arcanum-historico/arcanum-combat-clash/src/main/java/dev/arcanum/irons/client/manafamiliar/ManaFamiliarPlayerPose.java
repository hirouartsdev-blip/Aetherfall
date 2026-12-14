package dev.arcanum.irons.client.manafamiliar;

/** Minecraft-independent arm targets shared by both views of the affectionate idle. */
public final class ManaFamiliarPlayerPose {
    public record Arm(float x, float y, float z) {}
    public record Arms(Arm right, Arm left, float blend) {}
    public record Camera(float pitch, float yaw) {}
    private static final ThreadLocal<Boolean> FIRST_PERSON = ThreadLocal.withInitial(() -> false);

    public static Arms sample(ManaFamiliarIdleTimeline.Pose pose) {
        float blend = pose.petting() ? pose.blend() : 0;
        float stroke = Float.isFinite(pose.stroke()) ? Math.clamp(pose.stroke(), 0, 1) : 0;
        return new Arms(new Arm(-1.02F, -0.44F, 0.02F), new Arm(-1.82F + stroke * 0.045F, 0.85F, -0.16F), blend);
    }

    /** Camera axes: positive pitch looks down; yaw converts the body-facing frame into the view-facing frame. */
    public static Camera camera(float bodyYawDegrees, float viewYawDegrees, float viewPitchDegrees) {
        float radians = (float) (Math.PI / 180);
        return new Camera(viewPitchDegrees * radians, (viewYawDegrees - bodyYawDegrees) * radians);
    }

    public static boolean firstPersonPass() { return FIRST_PERSON.get(); }

    static boolean beginFirstPerson() {
        boolean previous = FIRST_PERSON.get();
        FIRST_PERSON.set(true);
        return previous;
    }

    static void endFirstPerson(boolean previous) {
        if (previous) FIRST_PERSON.set(true);
        else FIRST_PERSON.remove();
    }

    private ManaFamiliarPlayerPose() {}
}
