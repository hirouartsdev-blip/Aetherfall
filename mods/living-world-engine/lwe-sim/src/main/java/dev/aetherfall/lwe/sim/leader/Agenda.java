package dev.aetherfall.lwe.sim.leader;

import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;

/** O que o líder quer para o povoado, conforme a personalidade dele. */
public enum Agenda {
    /** Armar e se impor: mais disposição para atacar. */
    WARLIKE("fortalecer as defesas e mostrar força"),
    /** Comerciar: menos guerra, mais contato com os vizinhos. */
    MERCHANT("fazer negócio com os vizinhos"),
    /** Crescer em paz: casas, lavouras, gente nova. */
    BUILDER("crescer em paz"),
    /** Explorar: mandar gente ver o que há além das colinas. */
    EXPLORER("explorar as terras em volta");

    private final String goal;

    Agenda(String goal) {
        this.goal = goal;
    }

    /** Frase curta: "crescer em paz". */
    public String goal() {
        return goal;
    }

    public static Agenda of(Personality p) {
        float aggr = p.get(Trait.AGGRESSION), courage = p.get(Trait.COURAGE), soc = p.get(Trait.SOCIABILITY),
                cur = p.get(Trait.CURIOSITY), emp = p.get(Trait.EMPATHY), loy = p.get(Trait.LOYALTY);
        float war = aggr * 0.6f + courage * 0.4f;
        float merchant = soc * 0.6f + cur * 0.2f + (1 - aggr) * 0.2f;
        float builder = emp * 0.4f + loy * 0.4f + (1 - aggr) * 0.2f;
        float explorer = cur * 0.7f + courage * 0.3f;
        Agenda best = BUILDER;
        float score = builder;
        if (war > score) { best = WARLIKE; score = war; }
        if (merchant > score) { best = MERCHANT; score = merchant; }
        if (explorer > score) { best = EXPLORER; }
        return best;
    }

    /** Ajuste da vontade de guerra que vem da facção (0..1). */
    public float militarism(float base) {
        float v = switch (this) {
            case WARLIKE -> base + 0.25f;
            case MERCHANT -> base - 0.2f;
            case BUILDER -> base - 0.25f;
            case EXPLORER -> base - 0.1f;
        };
        return Math.max(0f, Math.min(1f, v));
    }
}
