package dev.aetherfall.lwe.sim.memory;

import java.util.List;

/**
 * Opinião de alguém sobre um sujeito. Não é uma barra de amizade: cada dimensão é separada.
 * Gratidão e ressentimento podem ser altos ao mesmo tempo ("ajuda, mas não confia").
 *
 * @param trust       -1..1
 * @param fear        0..1
 * @param gratitude   0..1
 * @param resentment  0..1
 * @param respect     -1..1
 * @param familiarity 0..1 (quanto conhece o sujeito)
 */
public record Opinion(float trust, float fear, float gratitude, float resentment, float respect, float familiarity) {
    public static final Opinion NONE = new Opinion(0, 0, 0, 0, 0, 0);

    public boolean isUnknown() {
        return familiarity == 0 && trust == 0 && fear == 0 && gratitude == 0 && resentment == 0 && respect == 0;
    }

    /** Média ponderada; pesos ≤ 0 são ignorados. Lista vazia → {@link #NONE}. */
    public static Opinion weightedMean(List<Opinion> opinions, List<Float> weights) {
        if (opinions.size() != weights.size()) throw new IllegalArgumentException("Tamanhos diferentes");
        double t = 0, f = 0, g = 0, r = 0, s = 0, m = 0, w = 0;
        for (int i = 0; i < opinions.size(); i++) {
            float wi = weights.get(i);
            if (wi <= 0) continue;
            Opinion o = opinions.get(i);
            t += o.trust * wi;
            f += o.fear * wi;
            g += o.gratitude * wi;
            r += o.resentment * wi;
            s += o.respect * wi;
            m += o.familiarity * wi;
            w += wi;
        }
        if (w == 0) return NONE;
        return new Opinion((float) (t / w), (float) (f / w), (float) (g / w), (float) (r / w), (float) (s / w), (float) (m / w));
    }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT, "conf=%.2f medo=%.2f grat=%.2f ress=%.2f resp=%.2f fam=%.2f",
                trust, fear, gratitude, resentment, respect, familiarity);
    }
}
