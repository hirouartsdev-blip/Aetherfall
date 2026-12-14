package dev.arcanum.visualbridge.progression;

/** A birth category, not a fixed mana amount, class or progression level. */
public enum ManaTier {
    NO_MANA, NORMAL, ABOVE_AVERAGE, HIGH, GOD;

    public static ManaTier fromPercentile(double percentile, double above, double high, double god) {
        if (percentile >= 1 - god) return GOD;
        if (percentile >= 1 - god - high) return HIGH;
        if (percentile >= 1 - god - high - above) return ABOVE_AVERAGE;
        return NORMAL;
    }
}
