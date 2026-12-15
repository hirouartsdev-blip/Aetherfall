package dev.arcanum.irons.client.armedguard;

/** Kinematic regression: the support hand meets the hilt in front of the body, including left-handed skins. */
public final class ArmedGuardStanceAcceptance {
    private static int checks;

    public static void main(String[] args) {
        for (int serial = 0; serial < 4; serial++) {
            for (int quarterTick = 0; quarterTick <= 40; quarterTick++) {
                var motion = ArmedGuardMotion.sample(serial, quarterTick / 4F, 10);
                for (boolean mainRight : new boolean[] {true, false}) {
                    var main = ArmedGuardStance.arm(mainRight, false, true, motion.side(), motion.recoil());
                    var support = ArmedGuardStance.arm(mainRight, true, true, motion.side(), motion.recoil());
                    double[] grip = wrist(main, mainRight);
                    double[] supportingGrip = wrist(support, !mainRight);
                    expect(grip[2] < -7 && supportingGrip[2] < -6, "both lowered hands stay in front of the chest");
                    expect(Math.abs(grip[0]) < 2 && Math.abs(supportingGrip[0]) < 2,
                            "a sword is held near the center instead of beside the shoulder");
                    expect(distance(grip, supportingGrip) < 2.5,
                            "the second hand stays at the hilt throughout alternating blocks and recoil");
                    var mirrored = ArmedGuardStance.arm(!mainRight, false, true, motion.side(), motion.recoil());
                    expect(main.x() == mirrored.x() && main.y() == -mirrored.y() && main.z() == -mirrored.z(),
                            "left-handed skins mirror the existing arms without another body");
                    var view = ArmedGuardStance.view(mainRight, true, true, motion.side(), motion.recoil());
                    expect(view != null && view.y() > 0 && view.z() < 0, "support hand is lifted and moved forward in first person");
                    for (boolean supportHand : new boolean[] {false, true}) {
                        var cameraView = ArmedGuardStance.view(mainRight, supportHand, true, motion.side(), motion.recoil());
                        var punchyView = ArmedGuardStance.inPunchyBasis(cameraView);
                        for (double[] point : new double[][] {{0, 0, 0}, {.2, -.4, -.7}, {-.3, .6, -.1}}) {
                            double[] expected = transform(cameraView, flipped(point));
                            double[] nativeResult = flipped(transform(punchyView, point));
                            expect(distance(expected, nativeResult) < .000001,
                                    "Punchy's inverted native basis raises and turns each existing arm in the same camera-space direction as vanilla");
                        }
                    }
                }
            }
        }
        expect(ArmedGuardStance.arm(true, true, false, 0, 0) == null, "a one-handed blade leaves the spare arm alone");
        for (boolean support : new boolean[] {false, true}) {
            var lowered = ArmedGuardStance.arm(true, support, true, -1, 0);
            var before = new ArmedGuardStance.Arm(lowered.x() - .18F, lowered.y(), lowered.z());
            double drop = wrist(lowered, !support)[1] - wrist(before, !support)[1];
            expect(drop > 1.5 && drop < 1.8, "the relaxed base grip is lowered by about 1.5 to 2 model pixels");
            var hit = ArmedGuardStance.arm(true, support, true, -1, 1);
            expect(lowered.x() - hit.x() >= .159, "a confirmed block gives both original arms visible recoil");
        }
        for (boolean twoHands : new boolean[] {false, true}) {
            for (int punchyArms = 0; punchyArms <= 3; punchyArms++) {
                int total = Integer.bitCount(punchyArms);
                if (ArmedGuardStance.needsFallbackArm((punchyArms & 1) != 0, false, twoHands)) total++;
                if (ArmedGuardStance.needsFallbackArm((punchyArms & 2) != 0, true, twoHands)) total++;
                expect(total <= 2, "Punchy plus fallback can never draw more than the player's two existing arms");
                if (twoHands) expect(total == 2, "a two-handed guard keeps exactly two arms with or without Punchy");
            }
        }
        System.out.println("ARCANUM_ARMED_GUARD_STANCE PASS checks=" + checks + " twoHandsFront=true mirrored=true nativeOwnership=true");
    }

    private static double[] wrist(ArmedGuardStance.Arm pose, boolean right) {
        double sx = Math.sin(pose.x()), cx = Math.cos(pose.x());
        double sy = Math.sin(pose.y()), cy = Math.cos(pose.y());
        double sz = Math.sin(pose.z()), cz = Math.cos(pose.z());
        return new double[] {(right ? -5 : 5) + (cz * sy * sx - sz * cx) * 10,
                2 + (sz * sy * sx + cz * cx) * 10, cy * sx * 10};
    }

    private static double distance(double[] first, double[] second) {
        double x = first[0] - second[0], y = first[1] - second[1], z = first[2] - second[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double[] flipped(double[] point) { return new double[] {-point[0], -point[1], point[2]}; }

    private static double[] transform(ArmedGuardStance.View view, double[] point) {
        double rz = Math.toRadians(view.roll()), ry = Math.toRadians(view.yaw()), rx = Math.toRadians(view.pitch());
        double x = Math.cos(rz) * point[0] - Math.sin(rz) * point[1];
        double y = Math.sin(rz) * point[0] + Math.cos(rz) * point[1];
        double z = point[2];
        double nextX = Math.cos(ry) * x + Math.sin(ry) * z;
        double nextZ = -Math.sin(ry) * x + Math.cos(ry) * z;
        return new double[] {nextX + view.x(), Math.cos(rx) * y - Math.sin(rx) * nextZ + view.y(),
                Math.sin(rx) * y + Math.cos(rx) * nextZ + view.z()};
    }

    private static void expect(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }
    private ArmedGuardStanceAcceptance() {}
}
