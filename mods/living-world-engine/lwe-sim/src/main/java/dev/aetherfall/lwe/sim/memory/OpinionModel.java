package dev.aetherfall.lwe.sim.memory;

import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.Collection;

/**
 * Regras que transformam lembranças em opinião. Todas as constantes ficam aqui, num só lugar,
 * para facilitar o ajuste e os testes.
 */
public final class OpinionModel {
    /** Meia-vida base (dias) de lembranças positivas e negativas. */
    public static final double POSITIVE_HALF_LIFE_DAYS = 40;
    public static final double NEGATIVE_HALF_LIFE_DAYS = 25;
    /** Lembranças gravadas duram este fator a mais. */
    public static final double ENGRAVED_FACTOR = 8;

    private OpinionModel() {}

    public static double halfLifeDays(Deed deed, Personality p) {
        double base = deed.isNegative()
                ? NEGATIVE_HALF_LIFE_DAYS * (0.4 + 1.6 * p.get(Trait.GRUDGE))
                : POSITIVE_HALF_LIFE_DAYS * (0.7 + 0.6 * p.get(Trait.EMPATHY));
        return deed.engraved ? base * ENGRAVED_FACTOR : base;
    }

    /** Fator de 0 a 1 que diz quanto da lembrança ainda pesa depois do tempo passado. */
    public static double decay(Episode e, Personality p, long now) {
        double ageDays = Math.max(0, SimTime.days(now - e.tick()));
        return Math.pow(0.5, ageDays / halfLifeDays(e.deed(), p));
    }

    /** Peso atual da lembrança (sem contar o perdão). */
    public static double weight(Episode e, Personality p, long now) {
        double reinforcement = 1 + 0.15 * Math.min(e.reinforcements(), 10);
        return e.intensity() * e.fidelity() * e.closeness().weight * reinforcement * decay(e, p, now);
    }

    /** Importância para decidir o que esquecer quando a memória enche. */
    public static double salience(Episode e, Personality p, long now) {
        double w = weight(e, p, now);
        if (e.deed() == Deed.MET) w *= 0.3;
        return e.deed().engraved ? w * 4 : w;
    }

    /** Calcula a opinião sobre um sujeito a partir das lembranças sobre ele. */
    public static Opinion compute(Collection<Episode> aboutSubject, Personality p, long now) {
        if (aboutSubject.isEmpty()) return Opinion.NONE;
        double trust = 0, fear = 0, gratitude = 0, resentment = 0, respect = 0, familiarity = 0;
        for (Episode e : aboutSubject) {
            double w = weight(e, p, now);
            Deed d = e.deed();
            double neg = d.isNegative() ? w * (1 - e.forgiven()) : w;
            trust += d.trust * (d.trust < 0 ? neg : w);
            fear += d.fear * neg;
            gratitude += d.gratitude * w;
            resentment += d.resentment * neg;
            respect += d.respect * (d.respect < 0 ? neg : w);
            // Familiaridade cresce com qualquer contato e esquece bem devagar.
            familiarity += (0.3 + 0.7 * e.closeness().weight) * e.fidelity()
                    * Math.pow(0.5, SimTime.days(Math.max(0, now - e.tick())) / 120.0) * (1 + e.reinforcements());
        }
        float courage = p.get(Trait.COURAGE), grudge = p.get(Trait.GRUDGE), empathy = p.get(Trait.EMPATHY);
        return new Opinion(
                (float) Math.tanh(trust),
                saturate(fear * (1.3 - 0.6 * courage)),
                saturate(gratitude * (0.7 + 0.6 * empathy)),
                saturate(resentment * (0.6 + 0.8 * grudge)),
                (float) Math.tanh(respect),
                saturate(familiarity * 0.5));
    }

    private static float saturate(double x) {
        return x <= 0 ? 0f : (float) (1 - Math.exp(-x));
    }
}
