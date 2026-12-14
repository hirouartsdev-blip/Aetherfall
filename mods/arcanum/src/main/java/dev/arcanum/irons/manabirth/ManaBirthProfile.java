package dev.arcanum.irons.manabirth;

/** Current mana remains owned by Iron's. This stores only the player's stable natural reserve. */
public record ManaBirthProfile(int birthMana, ManaBirthTier tier, boolean legacy, double baseMana) {
    public static final int MAX_LEGACY_MANA = 1_000_000_000;

    public ManaBirthProfile(int birthMana, ManaBirthTier tier, boolean legacy) {
        this(birthMana, tier, legacy, birthMana);
    }

    public ManaBirthProfile {
        if (birthMana < 0 || birthMana > MAX_LEGACY_MANA || tier == null
                || !Double.isFinite(baseMana) || baseMana < 0 || baseMana > MAX_LEGACY_MANA
                || (birthMana == 0) != (tier == ManaBirthTier.NO_MANA)
                || (birthMana == 0) != (baseMana == 0)) {
            throw new IllegalArgumentException("Invalid mana birth profile");
        }
    }

    public boolean hasMana() {
        return birthMana > 0;
    }
}
