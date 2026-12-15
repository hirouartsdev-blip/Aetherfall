package dev.arcanum.irons.client.armedguard;

/** A gesture chooses exactly one native attack path, including failed specials, cancellation and repeated ticks. */
public final class ArmedGuardAttackModelAcceptance {
    private static int checks;

    public static void main(String[] args) {
        for (int duration = 0; duration <= 120; duration++) {
            var state = ArmedGuardAttackModel.press();
            int basics = 0, specialAttempts = 0;
            for (int tick = 0; tick < duration; tick++) {
                var step = ArmedGuardAttackModel.tick(state);
                state = step.state();
                if (step.action() == ArmedGuardAttackModel.Action.SPECIAL) specialAttempts++;
                expect(step.action() != ArmedGuardAttackModel.Action.BASIC,
                        "holding does not leak a basic attack to Better Combat's auto-attack path");
                expect(specialAttempts <= 1, "the same held button cannot retry a special or its cooldown failure");
            }
            var released = ArmedGuardAttackModel.release(state);
            if (released.action() == ArmedGuardAttackModel.Action.BASIC) basics++;
            expect(basics + specialAttempts == 1, "a completed physical click chooses one path, not a basic plus a special");
            expect(basics == (duration < ArmedGuardAttackModel.CHARGE_TICKS ? 1 : 0),
                    "a tap attacks normally and reaching eight held ticks consumes the tap");
            expect(specialAttempts == (duration >= ArmedGuardAttackModel.CHARGE_TICKS ? 1 : 0),
                    "the special is attempted once at 0.4 seconds even when its native API rejects it");
            expect(released.state().phase() == ArmedGuardAttackModel.Phase.IDLE, "release clears the gesture");
            var repeatedRelease = ArmedGuardAttackModel.release(released.state());
            expect(repeatedRelease.action() == ArmedGuardAttackModel.Action.NONE,
                    "a repeated release or stale input cannot generate an extra attack");
        }
        for (int canceledAt = 0; canceledAt <= 40; canceledAt++) {
            var state = ArmedGuardAttackModel.press();
            for (int tick = 0; tick < canceledAt; tick++) state = ArmedGuardAttackModel.tick(state).state();
            state = ArmedGuardAttackModel.cancel();
            for (int tick = 0; tick < 80; tick++) {
                var step = ArmedGuardAttackModel.tick(state);
                expect(step.action() == ArmedGuardAttackModel.Action.NONE,
                        "opening a menu, losing focus, changing weapon or dying cancels all later effects");
                state = step.state();
            }
            expect(ArmedGuardAttackModel.release(state).action() == ArmedGuardAttackModel.Action.NONE,
                    "releasing a canceled gesture never becomes a fallback attack");
        }
        for (int tap = 0; tap < 12; tap++) {
            var state = ArmedGuardAttackModel.press();
            expect(ArmedGuardAttackModel.release(state).action() == ArmedGuardAttackModel.Action.BASIC,
                    "rapid separate taps remain separate normal combo inputs");
        }
        System.out.println("ARCANUM_ARMED_GUARD_ATTACK_MODEL PASS checks=" + checks
                + " tapBasic=true holdSpecialOnce=true cooldownNoFallback=true cancelNoAttack=true");
    }

    private static void expect(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }
    private ArmedGuardAttackModelAcceptance() {}
}
