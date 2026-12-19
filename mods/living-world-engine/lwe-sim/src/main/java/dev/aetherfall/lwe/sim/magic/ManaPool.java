package dev.aetherfall.lwe.sim.magic;

/**
 * Mana de um mago com corpo. Cada magia gasta o custo dela (do Iron's Spells, ou o das poções sem ele); sem mana o mago
 * fica <b>esgotado</b>: para de lançar e recua, e só volta a lutar quando recupera metade da reserva. A mana volta
 * devagar em luta, mais rápido descansando e mais ainda dormindo, no ritmo da regra do servidor ({@link Rule}).
 *
 * <p>Não vai para o save: depois de reiniciar o servidor, todo mago acorda descansado.
 */
public final class ManaPool {
    /** Reserva cheia por grau: Aprendiz 100 ... Arquimago 300 (o jogador comum do Iron's tem 100). */
    public static float max(Circle c) {
        return 100f + 50f * c.ordinal();
    }

    /**
     * Regra de recuperação.
     * <ul>
     *   <li>{@code FAST}: parecida com a do Iron's sozinho (alguns pontos por segundo).</li>
     *   <li>{@code SCARCE}: a mesma do jogador com o Aetherfall Mana Economy do pack: a reserva enche em 8 horas reais
     *       (máximo ÷ 28.800 por segundo), 1,5× descansando e 2× dormindo (o NPC come na vila: conta como
     *       alimentado). O mago não recupera mais rápido que o jogador.</li>
     * </ul>
     */
    public enum Rule { FAST, SCARCE }

    private static volatile Rule rule = Rule.FAST;

    public static Rule rule() { return rule; }
    public static void setRule(Rule r) { rule = r; }

    /** Mana por segundo. */
    public static float regen(Circle c, Rest rest) {
        if (rule == Rule.SCARCE) {
            float perSecond = max(c) / 28_800f;
            return perSecond * switch (rest) {
                case FIGHTING -> 1f;
                case AWAKE -> 1.5f;
                case SLEEPING -> 2f;
            };
        }
        return switch (rest) {
            case FIGHTING -> 1f + 0.5f * c.ordinal();
            case AWAKE -> 4f + c.ordinal();
            case SLEEPING -> 8f + 2f * c.ordinal();
        };
    }

    public enum Rest { FIGHTING, AWAKE, SLEEPING }

    private float mana = -1;
    private boolean exhausted;

    public float mana(Circle c) {
        if (mana < 0) mana = max(c);
        return mana;
    }

    public boolean exhausted() { return exhausted; }

    /** Passaram {@code seconds} segundos. */
    public void tick(Circle c, Rest rest, float seconds) {
        mana = Math.min(max(c), mana(c) + regen(c, rest) * seconds);
        if (exhausted && mana >= max(c) * 0.5f) exhausted = false;
    }

    public boolean canPay(Circle c, float cost) {
        return !exhausted && mana(c) >= cost;
    }

    /** Gasta {@code cost}; devolve se pagou. */
    public boolean pay(Circle c, float cost) {
        if (!canPay(c, cost)) return false;
        mana = mana(c) - cost;
        return true;
    }

    /** Nenhuma magia que ele sabe cabe na mana que sobrou: esgotou. Devolve se acabou de esgotar agora. */
    public boolean exhaust() {
        if (exhausted) return false;
        exhausted = true;
        return true;
    }

    public float fraction(Circle c) {
        return mana(c) / max(c);
    }
}
