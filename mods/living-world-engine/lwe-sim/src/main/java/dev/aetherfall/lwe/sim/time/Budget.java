package dev.aetherfall.lwe.sim.time;

import java.util.function.LongSupplier;

/** Fatia de tempo de CPU disponível neste tick. Os trabalhos consultam {@link #hasTime()} entre unidades de trabalho. */
public final class Budget {
    private final LongSupplier clock;
    private final long deadline;

    Budget(LongSupplier clock, long deadline) {
        this.clock = clock;
        this.deadline = deadline;
    }

    public boolean hasTime() {
        return clock.getAsLong() < deadline;
    }

    public long remainingNanos() {
        return Math.max(0, deadline - clock.getAsLong());
    }

    /** Orçamento ilimitado, para testes e para comandos administrativos. */
    public static Budget unlimited() {
        return new Budget(() -> 0L, Long.MAX_VALUE);
    }
}
