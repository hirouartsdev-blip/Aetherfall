package dev.arcanum.visualbridge.progression;

/** Server calculation contract, shared with tests without a running Minecraft registry. */
public final class ManaRules {
    public static int configuredCost(int cost, double generic, double elemental, double affinity,
                                     double cap, double multiplier) {
        int discounted = discountedCost(cost, generic, elemental, affinity, cap);
        if (discounted == 0) return 0;
        double factor = Double.isFinite(multiplier) ? Math.clamp(multiplier, 0.1, 10.0) : 1.0;
        return (int) Math.clamp(Math.ceil(discounted * factor), 1.0, (double) Integer.MAX_VALUE);
    }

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
