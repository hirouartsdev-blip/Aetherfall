package dev.minezinho.ward;

/** Pure, real-time accounting shared by persistence and the status screen. */
public final class WardEconomy {
    public static double rate(double radius, double referenceRadius, double referenceMana, double hours) {
        return referenceMana / (hours * 3600.0) * Math.pow(radius / referenceRadius, 2);
    }
    public static double remaining(double mana, long previousMs, long nowMs, double rate) {
        return Math.max(0, mana - Math.max(0, (double) nowMs - previousMs) / 1000.0 * rate);
    }
    public static double accepted(double stored, double capacity, double offered) {
        if (!Double.isFinite(offered) || offered <= 0) return 0;
        return Math.min(offered, Math.max(0, capacity - stored));
    }
    private WardEconomy() {}
}
