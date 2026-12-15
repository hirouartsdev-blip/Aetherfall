package dev.arcanum.irons.nomanaskill;

/** Carries fractions across XP exchanges instead of rounding every point in the player's favor. */
public final class SkillPointCost {
    public record Quote(int experience, double nextCredit) {}

    public static Quote quote(int originalCost, double multiplier, double credit) {
        if (originalCost <= 0) return new Quote(0, 0);
        if (!Double.isFinite(multiplier) || multiplier < 1) multiplier = 1;
        if (!Double.isFinite(credit) || credit < 0 || credit >= 1) credit = 0;
        double due = originalCost / multiplier - credit;
        int cost = Math.max(1, (int) Math.ceil(due - 1.0e-9));
        double next = Math.max(0, Math.min(Math.nextDown(1.0), cost - due));
        return new Quote(cost, next);
    }

    private SkillPointCost() {}
}
