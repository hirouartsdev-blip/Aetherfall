package dev.arcanum.irons.armedguard;

/** Executable without a game process: exercises guard break, last-hit protection accounting and recovery boundaries. */
public final class ArmedGuardModelAcceptance {
    private static int checks;
    public static void main(String[] args) {
        var state = ArmedGuardModel.State.empty();
        state = ArmedGuardModel.defend(state, 6, 100, 1, 100);
        check(state.load() == 30 && !state.broken() && state.blockSerial() == 1, "first impact consumes guard");
        var waiting = ArmedGuardModel.tick(state, 100, 1, 109, false);
        check(waiting.load() == 30, "recovery waits half a second");
        check(ArmedGuardModel.tick(state, 100, 1, 110, true).load() == 30, "holding does not regenerate guard");
        check(ArmedGuardModel.tick(state, 100, 1, 110, false).load() == 29, "released guard recovers twenty per second");
        state = ArmedGuardModel.defend(state, 14, 100, 1, 110);
        check(state.load() == 100 && state.brokenTicks() == 60 && state.blockSerial() == 2, "last defended hit fills and breaks guard");
        var blocked = ArmedGuardModel.defend(state, 10, 100, 1, 111);
        check(blocked.equals(state), "broken guard cannot absorb another impact");
        for (int i = 1; i <= 59; i++) state = ArmedGuardModel.tick(state, 100, 1, 110 + i, true);
        check(state.broken() && state.load() > 0, "cannot reuse guard before complete recovery");
        state = ArmedGuardModel.tick(state, 100, 1, 170, true);
        check(!state.broken() && state.load() == 0, "guard becomes available exactly at full recovery");
        check(state.blockSerial() == 2, "breaking hit serial survives the entire recovery for recoil snapshots");
        for (float recovery : new float[] {.2f, .5f, 1, 2, 5}) {
            var broken = ArmedGuardModel.defend(ArmedGuardModel.State.empty(), 1000, 100, recovery, 0);
            int duration = broken.brokenTicks();
            check(duration == (int) Math.ceil(60 / recovery), "recovery attribute controls break duration");
            for (int tick = 1; tick <= duration; tick++) {
                broken = ArmedGuardModel.tick(broken, 100, recovery, tick, true);
                check(broken.load() >= 0 && broken.load() <= 100, "recovery stays inside bounds");
            }
            check(broken.load() == 0 && !broken.broken(), "all recovery rates converge to zero");
        }
        var higher = ArmedGuardModel.defend(ArmedGuardModel.State.empty(), 20, 150, 1, 0);
        check(!higher.broken() && higher.load() == 100, "capacity upgrade survives a previously breaking blow");
        check(ArmedGuardModel.defend(higher, Float.NaN, 150, 1, 1).equals(higher), "invalid damage does not poison the state");
        check(ArmedGuardModel.defend(higher, -1, 150, 1, 1).equals(higher), "negative damage cannot create guard");
        check(ArmedGuardModel.capacity(Float.NaN) == 100 && ArmedGuardModel.recovery(Float.NaN) == 1, "invalid attributes fall back safely");
        for (int yaw = -180; yaw <= 180; yaw += 30) {
            double frontX = -Math.sin(Math.toRadians(yaw)), frontZ = Math.cos(Math.toRadians(yaw));
            check(ArmedGuardModel.inFront(yaw, frontX, frontZ), "frontal melee follows player yaw");
            check(!ArmedGuardModel.inFront(yaw, -frontX, -frontZ), "rear attacks always bypass guard");
            check(!ArmedGuardModel.inFront(yaw, frontZ, -frontX), "strict side attacks are outside the guard");
        }
        check(!ArmedGuardModel.inFront(0, 0, 0), "coincident attacker has no defensible direction");
        check(!ArmedGuardModel.inFront(Float.NaN, 0, 1) && !ArmedGuardModel.inFront(0, Double.POSITIVE_INFINITY, 1), "non-finite directions cannot create a block");
        System.out.println("Armed guard model: " + checks + " checks passed.");
    }
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    private ArmedGuardModelAcceptance() {}
}
