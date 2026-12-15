package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;

/**
 * A moeda das vilas: a esmeralda. Quem compra paga primeiro em esmeraldas (do estoque da vila) e só completa em
 * mercadoria quando falta dinheiro. As esmeraldas não surgem do nada: entram pela mineração (vilas perto de minério de
 * esmeralda, ver {@code gatherables/emerald.json}), pelo comércio com o jogador (feira, naves mercantes, multas) e por um
 * pequeno caixa de fundação; daí circulam de vila em vila.
 */
public final class Treasury {
    public static final Key EMERALD = Key.of("minecraft", "emerald");
    /** Esmeraldas que a vila nunca gasta (troco para a feira e para multas). */
    public static final int KEEP = 2;
    /** Caixa de uma vila recém-fundada. */
    public static final int FOUNDING = 6;
    /** Quanto vale uma esmeralda em pontos de troca (o mesmo valor de {@link Prices}). */
    public static final float VALUE = 12f;

    private Treasury() {}

    /** Esmeraldas que a vila pode gastar agora. */
    public static int spendable(Settlement s) {
        return Math.max(0, s.stockpile().count(EMERALD) - KEEP);
    }

    /**
     * {@code payer} paga a {@code payee} até {@code value} pontos em esmeraldas (sem passar do valor: o troco que não
     * fecha numa esmeralda inteira fica para a mercadoria). Devolve quantas esmeraldas foram.
     */
    public static int pay(WorldSim sim, Settlement payer, Settlement payee, float value, long now) {
        int n = withdraw(sim, payer, value, now);
        if (n > 0) sim.stockIn(payee, EMERALD, n, StockReason.TRADED, now);
        return n;
    }

    /** Tira do caixa de {@code payer} até {@code value} pontos em esmeraldas (para quem vai levar o dinheiro). */
    public static int withdraw(WorldSim sim, Settlement payer, float value, long now) {
        int n = Math.min(spendable(payer), (int) Math.floor(value / VALUE));
        if (n <= 0) return 0;
        return sim.stockOut(payer, EMERALD, n, StockReason.TRADED, now);
    }
}
