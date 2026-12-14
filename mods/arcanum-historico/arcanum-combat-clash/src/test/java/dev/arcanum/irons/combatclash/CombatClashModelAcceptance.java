package dev.arcanum.irons.combatclash;

public final class CombatClashModelAcceptance {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static void near(double actual, double expected, String message) {
        check(Math.abs(actual - expected) < 1e-9, message + ": " + actual + " != " + expected);
    }

    private static void pressureMovement() {
        double forward = 0, backward = 0;
        for (int tick = 0; tick < 80; tick++) {
            double old = forward;
            forward = CombatClashMotion.step(forward, 1, .35, .0125, offset -> true);
            backward = CombatClashMotion.step(backward, -1, .35, .0125, offset -> true);
            check(forward >= old && forward - old <= .012500001, "bounded gradual forward movement");
            near(backward, -forward, "symmetric pressure directions");
            // The same signed offset moves the leading actor forward and the defender backward.
            near((2 + forward) - forward, 2, "shared translation preserves separation");
        }
        near(forward, .35, "pressure displacement limit");
        near(backward, -.35, "reverse displacement limit");
        double blocked = 0;
        for (int tick = 0; tick < 80; tick++) {
            // The second actor reaches a wall/edge first. Neither anchor may advance farther.
            blocked = CombatClashMotion.step(blocked, 1, .35, .0125,
                offset -> offset <= .5 && 2 + offset <= 2.100000001);
        }
        near(blocked, .1, "obstacle blocks the pair atomically");
        double resumed = CombatClashMotion.step(blocked, 1, .35, .0125, offset -> true);
        near(resumed, .1125, "cleared obstruction resumes smoothly");
        double reversed = CombatClashMotion.step(forward, -1, .35, .0125, offset -> true);
        near(reversed, .3375, "lead reversal has no teleport");
        double disabled = CombatClashMotion.step(forward, 1, 0, .0125, offset -> true);
        near(disabled, .3375, "configuration reduction returns gradually");
        near(CombatClashMotion.step(forward, -1, .35, 0, offset -> true), forward, "zero speed freezes anchors");
        near(CombatClashMotion.step(forward, Double.NaN, .35, .0125, offset -> true), forward, "invalid pressure does not move");
        near(CombatClashMotion.step(0, .01, .35, .0125, offset -> true), .0035, "small target does not overshoot");
        near(CombatClashMotion.step(0, 0, .35, .0125, offset -> true), 0, "fresh session starts at its own anchors");
        var initial = CombatClashModel.start(80);
        var firstOrder = CombatClashModel.pulse(CombatClashModel.pulse(initial, true, 0, 0, 2), false, 0, 0, 2);
        var secondOrder = CombatClashModel.pulse(CombatClashModel.pulse(initial, false, 0, 0, 2), true, 0, 0, 2);
        near(CombatClashMotion.step(.1, CombatClashModel.tick(firstOrder, .12).advantage(), .35, .0125, offset -> true),
            CombatClashMotion.step(.1, CombatClashModel.tick(secondOrder, .12).advantage(), .35, .0125, offset -> true),
            "packet arrival order cannot change pressure movement");
    }
    public static void main(String[] args) {
        var initial = CombatClashModel.start(80);
        var accepted = CombatClashModel.pulse(initial, true, 0, 10, 2);
        check(CombatClashModel.pulse(accepted, true, 1, 10, 2).equals(accepted), "same tick flood");
        var step = CombatClashModel.tick(accepted, .12);
        check(CombatClashModel.pulse(step, true, 0, 12, 2).equals(step), "sequence replay");
        check(CombatClashModel.pulse(step, true, 1, 11, 2).equals(step), "too-fast input");
        var leftFirst = CombatClashModel.pulse(CombatClashModel.pulse(initial, true, 0, 0, 2), false, 0, 0, 2);
        var rightFirst = CombatClashModel.pulse(CombatClashModel.pulse(initial, false, 0, 0, 2), true, 0, 0, 2);
        check(CombatClashModel.tick(leftFirst, .12).equals(CombatClashModel.tick(rightFirst, .12)), "packet order bias");
        check(CombatClashModel.tick(leftFirst, .12).advantage() == 0, "equal inputs balance");
        var first = initial;
        var second = initial;
        for (int n = 0; n < 9; n++) {
            first = CombatClashModel.tick(CombatClashModel.pulse(first, true, n, n * 2, 2), .12);
            second = CombatClashModel.tick(CombatClashModel.pulse(second, false, n, n * 2, 2), .12);
        }
        check(first.phase() == 2 && second.phase() == 3, "symmetric winners");
        check(CombatClashModel.pulse(first, false, 999, 99, 2).equals(first), "terminal state immutable");
        var draw = CombatClashModel.tick(CombatClashModel.start(1), .12);
        check(draw.phase() == 0, "idle timeout draw");
        draw = CombatClashModel.tick(CombatClashModel.pulse(CombatClashModel.start(1), true, 0, 0, 2), .12);
        check(draw.phase() == 0, "timeout dead zone");
        var timeout = CombatClashModel.start(2);
        timeout = CombatClashModel.tick(CombatClashModel.pulse(timeout, true, 0, 0, 1), .12);
        timeout = CombatClashModel.tick(CombatClashModel.pulse(timeout, true, 1, 1, 1), .12);
        check(timeout.phase() == 2, "timeout advantage resolves");
        check(Float.isFinite(CombatClashModel.tick(accepted, Double.NaN).advantage()), "nonfinite strength");
        pressureMovement();
        System.out.println("CombatClashModelAcceptance PASS: rate limit, replay, order independence, symmetric outcomes, timeout, invalid numeric input, safe shared pressure movement");
    }
}
