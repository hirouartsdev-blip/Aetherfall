package dev.aetherfall.lwe.sim.time;

/** Conversões de tempo. A simulação conta em ticks de jogo (20 por segundo, 24.000 por dia). */
public final class SimTime {
    public static final long TICKS_PER_SECOND = 20;
    public static final long TICKS_PER_DAY = 24_000;

    private SimTime() {}

    public static long day(long tick) {
        return Math.floorDiv(tick, TICKS_PER_DAY);
    }

    public static double days(long ticks) {
        return ticks / (double) TICKS_PER_DAY;
    }

    public static long daysToTicks(double days) {
        return Math.round(days * TICKS_PER_DAY);
    }
}
