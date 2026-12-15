package dev.arcanum.irons.client.armedguard;

/** A physical press can become one ordinary attack or one special attempt, never both. */
public final class ArmedGuardAttackModel {
    public static final int CHARGE_TICKS = 8;
    public enum Phase { IDLE, PENDING, SPECIAL_ATTEMPTED }
    public enum Action { NONE, BASIC, SPECIAL }
    public record State(Phase phase, int ticksHeld) {
        public static State idle() { return new State(Phase.IDLE, 0); }
    }
    public record Step(State state, Action action) {}

    public static State press() { return new State(Phase.PENDING, 0); }
    public static Step tick(State state) {
        if (state.phase() != Phase.PENDING) return new Step(state, Action.NONE);
        int held = Math.min(CHARGE_TICKS, state.ticksHeld() + 1);
        return held >= CHARGE_TICKS
                ? new Step(new State(Phase.SPECIAL_ATTEMPTED, held), Action.SPECIAL)
                : new Step(new State(Phase.PENDING, held), Action.NONE);
    }
    public static Step release(State state) {
        return new Step(State.idle(), state.phase() == Phase.PENDING ? Action.BASIC : Action.NONE);
    }
    public static State cancel() { return State.idle(); }
    private ArmedGuardAttackModel() {}
}
