package dev.arcanum.irons.armedguard;

/** Physical guard accounting; independent of game classes for deterministic acceptance tests. */
public final class ArmedGuardModel {
    public record State(float load, int brokenTicks, int brokenDuration, long lastBlockTick, int blockSerial) {
        public static State empty() { return new State(0, 0, 0, Long.MIN_VALUE / 2, 0); }
        public boolean broken() { return brokenTicks > 0; }
    }
    public static State defend(State state, float damage, float capacity, float recovery, long tick) {
        if (state.broken() || !Float.isFinite(damage) || damage <= 0) return state;
        capacity = capacity(capacity);
        float load = Math.min(capacity, state.load + damage * 5);
        int duration = load >= capacity ? Math.max(1, (int) Math.ceil(60 / recovery(recovery))) : 0;
        return new State(load, duration, duration, tick, state.blockSerial == Integer.MAX_VALUE ? 1 : state.blockSerial + 1);
    }
    public static State tick(State state, float capacity, float recovery, long tick, boolean holding) {
        capacity = capacity(capacity);
        float load = Math.clamp(state.load, 0, capacity);
        if (state.broken()) {
            int remaining = state.brokenTicks - 1;
            load = remaining == 0 ? 0 : Math.max(0, load - capacity / Math.max(1, state.brokenDuration));
            return new State(load, remaining, state.brokenDuration, state.lastBlockTick, state.blockSerial);
        }
        if (!holding && tick - state.lastBlockTick >= 10) load = Math.max(0, load - recovery(recovery));
        return new State(load, 0, 0, state.lastBlockTick, state.blockSerial);
    }
    public static float capacity(float value) { return Float.isFinite(value) ? Math.clamp(value, 20, 1000) : 100; }
    public static float recovery(float value) { return Float.isFinite(value) ? Math.clamp(value, .2f, 5) : 1; }
    /** Pitch does not remove the player's horizontal facing, even when looking straight up or down. */
    public static boolean inFront(float yawDegrees, double deltaX, double deltaZ) {
        if (!Float.isFinite(yawDegrees) || !Double.isFinite(deltaX) || !Double.isFinite(deltaZ)
                || deltaX * deltaX + deltaZ * deltaZ < .0001) return false;
        double yaw = Math.toRadians(yawDegrees);
        return -Math.sin(yaw) * deltaX + Math.cos(yaw) * deltaZ > .000001;
    }
    private ArmedGuardModel() {}
}
