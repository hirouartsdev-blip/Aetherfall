package dev.arcanum.irons.combatclash;

/** Server-only contest arithmetic. Inputs in the same tick resolve together, independent of packet order. */
public final class CombatClashModel {
    public static final int ABORTED = 0, ACTIVE = 1, FIRST_WINS = 2, SECOND_WINS = 3;
    public record State(float advantage, int ticksRemaining, int phase,
                        int firstSequence, int secondSequence, long firstPulseAt, long secondPulseAt,
                        boolean firstPending, boolean secondPending) {}

    public static State start(int ticks) {
        return new State(0, Math.max(1, ticks), ACTIVE, -1, -1, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, false, false);
    }

    public static State pulse(State state, boolean first, int sequence, long now, int interval) {
        if (state.phase != ACTIVE || sequence < 0) return state;
        int previous = first ? state.firstSequence : state.secondSequence;
        long last = first ? state.firstPulseAt : state.secondPulseAt;
        if (sequence <= previous || now - last < Math.max(1, interval)
                || (first ? state.firstPending : state.secondPending)) return state;
        return new State(state.advantage, state.ticksRemaining, ACTIVE,
            first ? sequence : state.firstSequence, first ? state.secondSequence : sequence,
            first ? now : state.firstPulseAt, first ? state.secondPulseAt : now,
            first || state.firstPending, !first || state.secondPending);
    }

    public static State tick(State state, double strength) {
        if (state.phase != ACTIVE) return state;
        double bounded = Double.isFinite(strength) ? Math.clamp(strength, .001, 1) : .12;
        float value = (float) Math.clamp(state.advantage
            + ((state.firstPending ? 1 : 0) - (state.secondPending ? 1 : 0)) * bounded, -1, 1);
        int remaining = Math.max(0, state.ticksRemaining - 1);
        int phase = value >= 1 ? FIRST_WINS : value <= -1 ? SECOND_WINS : ACTIVE;
        if (remaining == 0 && phase == ACTIVE)
            phase = value > .15f ? FIRST_WINS : value < -.15f ? SECOND_WINS : ABORTED;
        return new State(value, remaining, phase, state.firstSequence, state.secondSequence,
            state.firstPulseAt, state.secondPulseAt, false, false);
    }
    private CombatClashModel() {}
}
