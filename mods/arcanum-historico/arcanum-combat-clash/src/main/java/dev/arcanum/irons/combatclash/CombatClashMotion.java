package dev.arcanum.irons.combatclash;

import java.util.function.DoublePredicate;

/** One shared server displacement: neither participant can advance without the other. */
public final class CombatClashMotion {
    public static double step(double current, double advantage, double distance, double speed,
                              DoublePredicate bothPathsSafe) {
        if (!Double.isFinite(current)) return 0;
        if (!Double.isFinite(advantage) || !Double.isFinite(distance) || !Double.isFinite(speed)) return current;
        double target = Math.clamp(advantage, -1, 1) * Math.clamp(distance, 0, .75);
        double limit = Math.clamp(speed, 0, .0125);
        double candidate = current + Math.clamp(target - current, -limit, limit);
        if (Math.abs(candidate - current) < 1e-9) return current;
        return bothPathsSafe.test(candidate) ? candidate : current;
    }

    private CombatClashMotion() {}
}
