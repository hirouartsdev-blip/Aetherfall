package dev.arcanum.irons.client.armedguard;

/** EMF 3.3.11 hook contract: the boolean means cancelled; false denotes a normally completed animation/copy. */
public final class ArmedGuardEmfPolicy {
    public static boolean shouldApply(boolean cancelled, boolean failed, boolean firstPerson, boolean hasGuardPose) {
        return !cancelled && !failed && !firstPerson && hasGuardPose;
    }
    private ArmedGuardEmfPolicy() {}
}
