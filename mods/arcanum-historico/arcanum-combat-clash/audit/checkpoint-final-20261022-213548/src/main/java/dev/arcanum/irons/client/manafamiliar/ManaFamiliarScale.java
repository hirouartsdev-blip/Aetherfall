package dev.arcanum.irons.client.manafamiliar;

/** Natural potential has visible weak/common/high/exceptional reveal sizes, independent of equipment. */
public final class ManaFamiliarScale {
    public static double revealScale(double maximumMana, double cap) {
        double mana = Double.isFinite(maximumMana) ? Math.max(0, maximumMana) : 0;
        double safeCap = Double.isFinite(cap) ? Math.clamp(cap, 1, 12) : 1;
        double result;
        if (mana <= 20) result = 0.66 + mana / 20 * 0.24;
        else if (mana <= 80) result = 0.90 + (mana - 20) / 60 * 0.50;
        else if (mana <= 200) result = 1.40 + (mana - 80) / 120 * 1.10;
        else if (mana <= 500) result = 2.50 + (mana - 200) / 300 * 2.00;
        else if (mana <= 1000) result = 4.50 + (mana - 500) / 500 * 3.00;
        else result = 7.50 + Math.log1p((mana - 1000) / 1000) / Math.log(2) * 0.50;
        return Math.clamp(result, 0.66, safeCap);
    }

    private ManaFamiliarScale() {}
}
