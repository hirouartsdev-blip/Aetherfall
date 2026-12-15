package dev.arcanum.irons.nomanaskill;

/** Client mirror has no authority; packet handlers always check the server's saved birth profile. */
public final class NoManaSkillClientState {
    private static NoManaSkillStatePayload state;
    static Runnable refreshUi = () -> {};

    public static void receive(NoManaSkillStatePayload payload) {
        boolean changed = !payload.equals(state);
        state = payload;
        if (changed) refreshUi.run();
    }
    public static void clear() { state = null; }
    public static boolean hasMana() { return state == null || state.hasMana(); }
    public static double multiplier() { return state == null ? 1 : state.pointMultiplier(); }
    public static double credit() { return state == null ? 0 : state.roundingCredit(); }
    public static double damageBonus() { return state == null ? 0 : state.damageBonus(); }
    public static double speedBonus() { return state == null ? 0 : state.speedBonus(); }

    public static int pointCost(int originalCost) {
        if (hasMana()) return originalCost;
        return SkillPointCost.quote(originalCost, multiplier(), credit()).experience();
    }

    public static void predictPurchase(int originalCost) {
        if (state == null || state.hasMana()) return;
        var quote = SkillPointCost.quote(originalCost, multiplier(), credit());
        state = new NoManaSkillStatePayload(false, multiplier(), quote.nextCredit(), damageBonus(), speedBonus());
    }

    private NoManaSkillClientState() {}
}
