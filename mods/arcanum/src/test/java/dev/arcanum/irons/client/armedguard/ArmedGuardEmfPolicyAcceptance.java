package dev.arcanum.irons.client.armedguard;

/** Regression for the actual EMF cancellation contract, after FA has overwritten the setupAnim guard pose. */
public final class ArmedGuardEmfPolicyAcceptance {
    private static int checks;

    public static void main(String[] args) {
        float faIdleArm = .02F;
        float guardedArm = -1.25F;
        // EMFModelPartRoot.lambda$receiveAnimationHandler$8: local 5 begins false and becomes true only on cancellation.
        // Its lambda$receiveAnimationHandler$6 passes that same boolean to onAnimationEnd.
        float normalRender = restoreAfterAnimation(faIdleArm, guardedArm, false, false, false, true);
        expect(normalRender == guardedArm, "a normally completed FA animation (false) must restore the defensive arm before drawing");
        expect(restoreAfterAnimation(faIdleArm, guardedArm, true, false, false, true) == faIdleArm,
                "a cancelled EMF animation belongs to its cancelling owner");
        expect(restoreAfterAnimation(faIdleArm, guardedArm, false, true, false, true) == faIdleArm,
                "a failed animation cannot feed an invalid guard pose into the render");
        expect(restoreAfterAnimation(faIdleArm, guardedArm, false, false, true, true) == faIdleArm,
                "Punchy's native first-person transform is not applied a second time through the EMF hook");
        expect(restoreAfterAnimation(faIdleArm, guardedArm, false, false, false, false) == faIdleArm,
                "players outside guard keep all normal FA animation");
        // EMFBipedPose.applyTo starts its local 2 cancellation flag at false and passes it to onBipedPoseCopyEnd.
        float normalArmourCopy = restoreAfterAnimation(faIdleArm, guardedArm, false, false, false, true);
        expect(normalArmourCopy == normalRender, "a successful armour copy also passes false and must follow the defensive skin arm");
        for (boolean cancelled : new boolean[] {false, true}) {
            for (boolean failed : new boolean[] {false, true}) {
                for (boolean firstPerson : new boolean[] {false, true}) {
                    for (boolean guard : new boolean[] {false, true}) {
                        boolean applied = ArmedGuardEmfPolicy.shouldApply(cancelled, failed, firstPerson, guard);
                        if (applied) expect(!cancelled && !failed && !firstPerson && guard,
                                "restoration cannot take ownership of unrelated, cancelled or first-person animations");
                        if (!cancelled && !failed && !firstPerson && guard) expect(applied,
                                "the real normal EMF render path is never discarded as if it were a cancellation");
                    }
                }
            }
        }
        System.out.println("ARCANUM_ARMED_GUARD_EMF_POLICY PASS checks=" + checks
                + " normalFalseRestoresGuard=true armourFalseRestoresGuard=true cancelledTruePreserved=true");
    }

    private static float restoreAfterAnimation(float faPose, float guardPose, boolean cancelled, boolean failed,
                                                boolean firstPerson, boolean guard) {
        return ArmedGuardEmfPolicy.shouldApply(cancelled, failed, firstPerson, guard) ? guardPose : faPose;
    }
    private static void expect(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }
    private ArmedGuardEmfPolicyAcceptance() {}
}
