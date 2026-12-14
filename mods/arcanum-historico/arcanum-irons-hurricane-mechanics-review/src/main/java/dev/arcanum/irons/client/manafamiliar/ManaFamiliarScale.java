package dev.arcanum.irons.client.manafamiliar;

/** Same smooth reveal growth used by the legacy mana familiar. */
public final class ManaFamiliarScale {
    public static double revealScale(double maximumMana, double cap) {
        double mana = Double.isFinite(maximumMana) ? Math.max(0, maximumMana) : 0;
        double safeCap = Double.isFinite(cap) ? Math.clamp(cap, 1, 12) : 1;
        return Math.clamp(1 + 1.5 * Math.log1p(mana / 100) / Math.log(2), 1, safeCap);
    }

    private ManaFamiliarScale() {}
}
