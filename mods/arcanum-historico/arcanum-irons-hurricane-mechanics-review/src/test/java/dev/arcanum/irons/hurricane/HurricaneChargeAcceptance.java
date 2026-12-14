package dev.arcanum.irons.hurricane;

/** Executable without Minecraft or optional mods; does not pretend to exercise network or native payment. */
public final class HurricaneChargeAcceptance {
    private static int checks;
    public static void main(String[] args) {
        var charge = new HurricaneChargeSession(100, 12, 600, 30);
        require(!charge.ready(111), "minimum time is authoritative");
        require(charge.ready(112), "ready at twelve server ticks");
        require(charge.phase() == HurricaneChargeSession.Phase.CHARGING, "ready never launches automatically");
        require(charge.elapsed(129) == 12, "progress saturates without scaling power");
        require(charge.hold(120), "held session refreshes");
        require(charge.release(125), "explicit valid release enters commit");
        require(charge.committing(125), "only accepted release opens commit");
        require(!charge.release(125) && !charge.hold(125), "repeat release and hold cannot replay commit");
        charge.finish();
        require(!charge.release(126), "completed session never launches again");

        var early = new HurricaneChargeSession(0, 12, 600, 30);
        require(!early.release(11), "early release cannot enter commit");
        early.cancel();
        require(!early.release(12), "cancel never becomes release");

        var abandoned = new HurricaneChargeSession(0, 12, 600, 30);
        require(!abandoned.release(30) && !abandoned.hold(30), "expired keepalive cannot revive");
        require(!abandoned.committing(30), "missing client does not launch");
        var longHold = new HurricaneChargeSession(0, 12, 600, 30);
        for (int tick = 10; tick < 600; tick += 10) require(longHold.hold(tick), "refresh before deadline");
        require(!longHold.release(600), "maximum charge deadline cancels instead of auto launch");
        require(!longHold.hold(600), "deadline cannot be extended by keepalive");
        var rollback = new HurricaneChargeSession(100, 12, 600, 30);
        require(!rollback.hold(99) && !rollback.release(99), "clock rollback is invalid");
        System.out.println("Hurricane charge acceptance: " + checks + " checks PASS");
    }
    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    private HurricaneChargeAcceptance() { }
}
