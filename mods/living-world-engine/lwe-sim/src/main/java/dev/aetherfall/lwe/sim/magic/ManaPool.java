package dev.aetherfall.lwe.sim.magic;

/**
 * Mana de um mago com corpo. Cada magia gasta o custo dela (do Iron's Spells, ou o das poções sem ele); sem mana o mago
 * fica <b>esgotado</b>: para de lançar e recua, e só volta a lutar quando recupera metade da reserva. A mana volta
 * devagar em luta, mais rápido descansando e mais ainda dormindo.
 *
 * <p>Não vai para o save: depois de reiniciar o servidor, todo mago acorda descansado.
 */
public final class ManaPool {
    /** Reserva cheia por grau: Aprendiz 100 ... Arquimago 300 (o jogador comum do Iron's tem 100). */
    public static float max(Circle c) {
        return 100f + 50f * c.ordinal();
    }

    /** Mana por segundo. */
    public static float regen(Circle c, Rest rest) {
        float base = switch (rest) {
            case FIGHTING -> 1f + 0.5f * c.ordinal();
            case AWAKE -> 4f + c.ordinal();
            case SLEEPING -> 8f + 2f * c.ordinal();
        };
        return base;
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
