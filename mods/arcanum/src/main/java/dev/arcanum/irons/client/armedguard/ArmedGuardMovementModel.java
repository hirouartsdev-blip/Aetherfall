package dev.arcanum.irons.client.armedguard;

/** Matches the native shield's input multiplier without adding attributes or changing movement keys. */
public final class ArmedGuardMovementModel {
    public record Eligibility(boolean localReady, boolean confirmed, boolean unlocked, int brokenTicks,
            boolean holding, boolean sameEquipment, boolean nativeItemUse, boolean passenger) {
        public boolean active() {
            return localReady && confirmed && unlocked && brokenTicks == 0 && holding && sameEquipment
                    && !nativeItemUse && !passenger;
        }
    }
    public record Axes(float strafe, float forward) {}

    public static Axes apply(float strafe, float forward, Eligibility state) {
        return state.active() ? new Axes(strafe * .2F, forward * .2F) : new Axes(strafe, forward);
    }

    private ArmedGuardMovementModel() {}
}
