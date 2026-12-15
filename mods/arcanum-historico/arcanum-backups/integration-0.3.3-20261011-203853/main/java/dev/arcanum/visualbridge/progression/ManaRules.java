package dev.arcanum.visualbridge.progression;

/** Server calculation contract, shared with tests without a running Minecraft registry. */
public final class ManaRules {
    public static int discountedCost(int cost, double generic, double elemental, double affinity, double cap) {
        if (cost <= 0) return 0;
        double reduction = Math.clamp(finite(generic) + finite(elemental) + finite(affinity), 0, Math.clamp(cap, 0, 0.8));
        return Math.max(1, (int) Math.ceil(cost * (1 - reduction)));
    }
    public static double revealScale(double maximumMana, double cap) {
        double mana = Math.max(0, finite(maximumMana));
        return Math.clamp(1 + 1.5 * Math.log1p(mana / 100) / Math.log(2), 1, Math.clamp(cap, 1, 12));
    }
    private static double finite(double value) { return Double.isFinite(value) ? value : 0; }
    private ManaRules() {}
}
