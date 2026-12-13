package dev.aetherfall.lwe.sim.memory;

import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.List;

/**
 * Perdão (seção 4.4). Perdoar reduz o peso das lembranças negativas, sem nunca apagá-las
 * (máximo {@link Episode#MAX_FORGIVEN}). Acontece depois de reparação (ações boas posteriores),
 * de tempo suficiente ou por empatia. Ações boas <em>anteriores</em> não contam.
 */
public final class Forgiveness {
    /** Prontidão mínima para perdoar. */
    public static final double THRESHOLD = 0.55;

    private Forgiveness() {}

    /**
     * Calcula a prontidão para perdoar o sujeito: 0 = nenhuma, 1 = total.
     * Retorna 0 se não houver nada negativo a perdoar.
     */
    public static double readiness(Mind mind, Subject subject, Personality p, long now) {
        List<Episode> about = mind.memory().about(subject);
        long lastOffense = Long.MIN_VALUE;
        double offense = 0;
        boolean engraved = false;
        for (Episode e : about) {
            if (!e.deed().isNegative() || e.forgiven() >= Episode.MAX_FORGIVEN) continue;
            lastOffense = Math.max(lastOffense, e.tick());
            offense += e.intensity() * e.fidelity() * e.closeness().weight * (1 - e.forgiven());
            engraved |= e.deed().engraved;
        }
        if (lastOffense == Long.MIN_VALUE) return 0;
        double reparation = 0;
        for (Episode e : about) {
            if (e.deed().isPositive() && e.tick() > lastOffense) {
                reparation += e.intensity() * e.fidelity() * e.closeness().weight * (1 + e.reinforcements());
            }
        }
        double daysSince = SimTime.days(now - lastOffense);
        float empathy = p.get(Trait.EMPATHY), grudge = p.get(Trait.GRUDGE);
        double r = 0.30 * empathy
                + 0.20 * (1 - grudge)
                + 0.35 * Math.min(1, reparation / Math.max(offense, 0.1))
                + 0.15 * Math.min(1, daysSince / (10 + 50 * grudge));
        return engraved ? r * 0.7 : r;
    }

    /**
     * Considera perdoar. Se a prontidão passar do limite, reduz o peso das lembranças negativas
     * sobre o sujeito e retorna quanto foi perdoado nesta vez (0 se não perdoou).
     */
    public static float consider(Mind mind, Subject subject, Personality p, long now) {
        double r = readiness(mind, subject, p, now);
        if (r < THRESHOLD) return 0f;
        float amount = (float) (0.15 + 0.35 * (r - THRESHOLD) / (1 - THRESHOLD));
        mind.memory().replaceAll(
                e -> e.actor().equals(subject) && e.deed().isNegative(),
                e -> e.withForgiven(Math.min(Episode.MAX_FORGIVEN, e.forgiven() + amount)));
        mind.invalidate(subject);
        return amount;
    }
}
