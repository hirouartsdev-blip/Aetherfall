package dev.arcanum.visualbridge.progression;

import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import java.util.random.RandomGenerator;

/** Immutable birth identity. Current mana and growth remain owned by Ars and Skill Tree. */
public record ManaOrigin(int birthMana, int color, Element affinity, boolean spiritVisible, ManaTier tier) {
    // Arithmetic guard only: no category has a preset reserve or a category-specific cap.
    public static final int MAX_SAFE_MANA = 1_000_000_000;
    public static final int[] PALETTE = {0xFF85CC, 0x75B9FF, 0xB48AFF, 0x80E8A0, 0xFFD77B,
            0xFF7777, 0x79E8EF, 0xF1F3FF, 0x69DBC7, 0xFFB174, 0xE785FF};
    public ManaOrigin {
        if (birthMana < 0 || birthMana > MAX_SAFE_MANA || color < 0 || color > 0xFFFFFF || affinity == null
                || tier == null || ((birthMana == 0) != (tier == ManaTier.NO_MANA)))
            throw new IllegalArgumentException("Invalid magic origin");
    }
    public static ManaOrigin roll(RandomGenerator random, int nativeBase, double noManaChance,
                                  double aboveChance, double highChance, double godChance, double tailStrength) {
        if (nativeBase < 1 || noManaChance < 0 || noManaChance > 1 || aboveChance < 0 || highChance < 0
                || godChance < 0 || aboveChance + highChance + godChance > 1 || !Double.isFinite(tailStrength)
                || tailStrength < 0) throw new IllegalArgumentException("Invalid origin distribution");
        int color = PALETTE[random.nextInt(PALETTE.length)];
        Element school = Element.values()[random.nextInt(Element.values().length)];
        if (random.nextDouble() < noManaChance) return new ManaOrigin(0, color, school, false, ManaTier.NO_MANA);
        double percentile = random.nextDouble();
        // One continuous distribution: a common body and a rare, very long upper tail.
        double potential = 0.5 + 0.6 * percentile + tailStrength * Math.pow(percentile, 12) / (1 - percentile);
        int mana = (int) Math.clamp(Math.round(nativeBase * potential), 1L, (long) MAX_SAFE_MANA);
        return new ManaOrigin(mana, color, school, true,
                ManaTier.fromPercentile(percentile, aboveChance, highChance, godChance));
    }
    public boolean hasMana() { return tier != ManaTier.NO_MANA; }
    public ManaOrigin visible(boolean visible) { return new ManaOrigin(birthMana, color, affinity, visible && hasMana(), tier); }
}
