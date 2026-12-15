package dev.arcanum.irons.client.manafamiliar;

/** Verifies that the arm emote follows only the shared pet clock and is safe to nest in native renderers. */
public final class ManaFamiliarPlayerPoseAcceptance {
    private static int checks;

    public static void main(String[] args) {
        expect(!ManaFamiliarPlayerPose.firstPersonPass(), "normal renderer starts outside first person");
        boolean outer = ManaFamiliarPlayerPose.beginFirstPerson();
        expect(ManaFamiliarPlayerPose.firstPersonPass(), "hand pass enabled");
        boolean inner = ManaFamiliarPlayerPose.beginFirstPerson();
        ManaFamiliarPlayerPose.endFirstPerson(inner);
        expect(ManaFamiliarPlayerPose.firstPersonPass(), "nested renderer keeps outer pass");
        ManaFamiliarPlayerPose.endFirstPerson(outer);
        expect(!ManaFamiliarPlayerPose.firstPersonPass(), "hand pass cleaned up");
        for (int tick = 0; tick < 4000; tick++) {
            var idle = ManaFamiliarIdleTimeline.sample(tick + 0.5F);
            var arms = ManaFamiliarPlayerPose.sample(idle);
            expect(arms.blend() == 0 || idle.petting(), "arms raised only for pet");
            expect(arms.blend() >= 0 && arms.blend() <= 1, "bounded arm blend");
            for (var arm : new ManaFamiliarPlayerPose.Arm[]{arms.right(), arms.left()}) {
                expect(Float.isFinite(arm.x()) && Float.isFinite(arm.y()) && Float.isFinite(arm.z()), "finite model angles");
                expect(Math.abs(arm.x()) < Math.PI && Math.abs(arm.y()) < Math.PI && Math.abs(arm.z()) < Math.PI,
                        "no full-turn snapping");
            }
        }
        double wristY = 1.501 - (2.0 / 16 + Math.cos(-1.02) * 9.0 / 16);
        double wristForward = -Math.sin(-1.02) * 9.0 / 16;
        expect(Math.abs(wristY - 1.08) < 0.04, "right wrist at familiar landing height");
        expect(Math.abs(wristForward - 0.50) < 0.04, "right wrist at familiar forward distance");
        var fullPet = ManaFamiliarPlayerPose.sample(ManaFamiliarIdleTimeline.sample(860));
        double[] rightPalm = point(-5.0 / 16, -1.0 / 16, 9.0 / 16, fullPet.right());
        expect(Math.abs(rightPalm[0] - 0.16) < 0.025, "right palm near familiar lateral position");
        expect(Math.abs(rightPalm[1] - 1.08) < 0.025, "right palm near familiar height");
        expect(Math.abs(rightPalm[2] - 0.50) < 0.05, "right palm near familiar forward position");
        double[] leftFingers = point(5.0 / 16, 1.0 / 16, 10.0 / 16, fullPet.left());
        expect(Math.abs(leftFingers[0] - 0.16) < 0.12 && Math.abs(leftFingers[2] - 0.50) < 0.12,
                "left fingers meet the head within its width");
        expect(Math.abs(leftFingers[1] - 1.46) < 0.06, "left fingers meet the head at the crown");
        // Compare the hand projection with an independent world-space camera basis at many angles.
        for (int bodyYaw : new int[]{-170, -90, 0, 75, 179}) {
            for (int viewOffset : new int[]{-50, -20, 0, 25, 50}) {
                for (int pitch : new int[]{-65, -30, 0, 30, 65}) {
                    int viewYaw = bodyYaw + viewOffset;
                    var camera = ManaFamiliarPlayerPose.camera(bodyYaw, viewYaw, pitch);
                    double[] familiar = cameraProject(0.16, 1.08 - 1.62, 0.50, camera);
                    double[] physical = worldProject(0.16, 1.08 - 1.62, 0.50, bodyYaw, viewYaw, pitch);
                    expect(distance(familiar, physical) < 0.000002, "body-to-view yaw and pitch match the world camera");
                    double[] hand = cameraProject(rightPalm[0], rightPalm[1] - 1.62, rightPalm[2], camera);
                    expect(distance(hand, familiar) < 0.05, "familiar stays on the palm while looking in any direction");
                    double[] fingers = cameraProject(leftFingers[0], leftFingers[1] - 1.62, leftFingers[2], camera);
                    double[] crown = cameraProject(0.16, 1.46 - 1.62, 0.50, camera);
                    expect(distance(fingers, crown) < 0.14, "petting fingers stay beside the crown in the same view");
                }
            }
        }
        System.out.println("ARCANUM_FAMILIAR_PLAYER_POSE PASS checks=" + checks + " rightPalmAligned=true sharedPetClock=true");
    }

    private static void expect(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    /** ModelPart's Z/Y/X rotation order and the player's native upright transform. */
    private static double[] point(double pivotX, double localX, double localY, ManaFamiliarPlayerPose.Arm arm) {
        double yAfterX = Math.cos(arm.x()) * localY, zAfterX = Math.sin(arm.x()) * localY;
        double xAfterY = Math.cos(arm.y()) * localX + Math.sin(arm.y()) * zAfterX;
        double zAfterY = -Math.sin(arm.y()) * localX + Math.cos(arm.y()) * zAfterX;
        double xAfterZ = Math.cos(arm.z()) * xAfterY - Math.sin(arm.z()) * yAfterX;
        double yAfterZ = Math.sin(arm.z()) * xAfterY + Math.cos(arm.z()) * yAfterX;
        return new double[]{-pivotX - xAfterZ, 1.501 - 2.0 / 16 - yAfterZ, -zAfterY};
    }

    private static double[] cameraProject(double right, double height, double forward, ManaFamiliarPlayerPose.Camera camera) {
        double x = Math.cos(camera.yaw()) * right - Math.sin(camera.yaw()) * forward;
        double z = -Math.sin(camera.yaw()) * right - Math.cos(camera.yaw()) * forward;
        return new double[]{x, Math.cos(camera.pitch()) * height - Math.sin(camera.pitch()) * z,
                Math.sin(camera.pitch()) * height + Math.cos(camera.pitch()) * z};
    }

    private static double[] worldProject(double right, double height, double forward, float bodyYaw, float viewYaw, float pitch) {
        double body = Math.toRadians(bodyYaw), view = Math.toRadians(viewYaw), tilt = Math.toRadians(pitch);
        double worldX = -Math.cos(body) * right - Math.sin(body) * forward;
        double worldZ = -Math.sin(body) * right + Math.cos(body) * forward;
        double cameraRight = -Math.cos(view) * worldX - Math.sin(view) * worldZ;
        double horizontalForward = -Math.sin(view) * worldX + Math.cos(view) * worldZ;
        return new double[]{cameraRight, Math.cos(tilt) * height + Math.sin(tilt) * horizontalForward,
                Math.sin(tilt) * height - Math.cos(tilt) * horizontalForward};
    }

    private static double distance(double[] first, double[] second) {
        double x = first[0] - second[0], y = first[1] - second[1], z = first[2] - second[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private ManaFamiliarPlayerPoseAcceptance() {}
}
