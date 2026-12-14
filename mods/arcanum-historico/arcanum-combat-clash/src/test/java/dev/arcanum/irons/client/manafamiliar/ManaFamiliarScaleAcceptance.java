package dev.arcanum.irons.client.manafamiliar;

/** Potential tiers remain visibly different while old extraordinary reserves obey the rendering cap. */
public final class ManaFamiliarScaleAcceptance {
    public static void main(String[] args) {
        double previous = ManaFamiliarScale.revealScale(0, 8);
        for (int mana = 1; mana <= 20_000; mana++) {
            double current = ManaFamiliarScale.revealScale(mana, 8);
            require(Double.isFinite(current) && current >= previous && current >= .66 && current <= 8, "Finite monotone size");
            previous = current;
        }
        require(ManaFamiliarScale.revealScale(20, 8) == .9, "Weak potential small");
        require(ManaFamiliarScale.revealScale(80, 8) == 1.4, "Common minimum visible");
        require(ManaFamiliarScale.revealScale(200, 8) == 2.5, "Common upper size");
        require(ManaFamiliarScale.revealScale(500, 8) == 4.5, "High potential larger");
        require(ManaFamiliarScale.revealScale(1000, 8) == 7.5, "Exceptional potential exceptional size");
        require(ManaFamiliarScale.revealScale(1_000_000_000, 8) == 8, "Legacy remains capped");
        require(ManaFamiliarScale.revealScale(Double.NaN, 8) == .66, "Invalid input safe");
        System.out.println("Mana familiar potential scale acceptance passed: 20007 checks");
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private ManaFamiliarScaleAcceptance() { }
}
