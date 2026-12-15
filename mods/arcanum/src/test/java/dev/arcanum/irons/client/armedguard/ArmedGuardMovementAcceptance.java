package dev.arcanum.irons.client.armedguard;

/** Gameplay contract: hold+confirmation is required, native item use cannot receive a second shield slowdown. */
public final class ArmedGuardMovementAcceptance {
    private static int checks;

    public static void main(String[] args) {
        var active = new ArmedGuardMovementModel.Eligibility(true, true, true, 0, true, true, false, false);
        for (float x : new float[] {-1, -.70710677F, -.3F, 0, .3F, .70710677F, 1}) {
            for (float z : new float[] {-1, -.70710677F, -.3F, 0, .3F, .70710677F, 1}) {
                var axes = ArmedGuardMovementModel.apply(x, z, active);
                expect(near(axes.strafe(), x * .2F) && near(axes.forward(), z * .2F),
                        "confirmed guarding uses exactly vanilla shield's 20% forward/strafe impulse, including diagonals");
                for (var inactive : new ArmedGuardMovementModel.Eligibility[] {
                        new ArmedGuardMovementModel.Eligibility(false, true, true, 0, true, true, false, false),
                        new ArmedGuardMovementModel.Eligibility(true, false, true, 0, true, true, false, false),
                        new ArmedGuardMovementModel.Eligibility(true, true, false, 0, true, true, false, false),
                        new ArmedGuardMovementModel.Eligibility(true, true, true, 1, true, true, false, false),
                        new ArmedGuardMovementModel.Eligibility(true, true, true, 0, false, true, false, false),
                        new ArmedGuardMovementModel.Eligibility(true, true, true, 0, true, false, false, false),
                        new ArmedGuardMovementModel.Eligibility(true, true, true, 0, true, true, true, false),
                        new ArmedGuardMovementModel.Eligibility(true, true, true, 0, true, true, false, true) }) {
                    var normal = ArmedGuardMovementModel.apply(x, z, inactive);
                    expect(normal.strafe() == x && normal.forward() == z,
                            "release, broken guard, changed weapon, lost snapshot, native item use and vehicle restore untouched movement");
                    expect(!inactive.active(), "sprint is vetoed only during an active confirmed local guard");
                }
                var restored = ArmedGuardMovementModel.apply(x, z,
                        new ArmedGuardMovementModel.Eligibility(true, false, true, 0, false, true, false, false));
                expect(restored.strafe() == x && restored.forward() == z,
                        "releasing guard restores raw input immediately rather than retaining a speed modifier");
            }
        }
        var nativeUse = new ArmedGuardMovementModel.Eligibility(true, true, true, 0, true, true, true, false);
        var shieldInput = ArmedGuardMovementModel.apply(.2F, .2F, nativeUse);
        expect(shieldInput.strafe() == .2F && shieldInput.forward() == .2F,
                "an existing native shield/use slowdown can never be multiplied again into 4% movement");
        System.out.println("ARCANUM_ARMED_GUARD_MOVEMENT PASS checks=" + checks
                + " shieldMultiplier=.2 confirmedOnly=true immediateRelease=true noNativeDoubleSlow=true");
    }

    private static boolean near(float first, float second) { return Math.abs(first - second) < .000001F; }
    private static void expect(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }
    private ArmedGuardMovementAcceptance() {}
}
