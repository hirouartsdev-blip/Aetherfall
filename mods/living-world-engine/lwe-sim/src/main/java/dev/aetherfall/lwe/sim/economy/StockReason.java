package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Por que algo entrou ou saiu do estoque de um assentamento. */
public enum StockReason {
    /** Coletado por um corpo e entregue no depósito (coleta física, perto de jogadores). */
    GATHERED,
    /** Produzido pela simulação abstrata, longe dos jogadores. */
    PRODUCED,
    /** Comido ou gasto pelos moradores. */
    CONSUMED,
    /** Semente usada no plantio. */
    PLANTED,
    /** Ração dada aos animais para procriar. */
    FED,
    /** Ingrediente que virou outra comida (sai negativo) e o prato pronto (entra positivo). */
    COOKED,
    /** Retirado por um morador para trabalhar ou carregar. */
    WITHDRAWN,
    /** Devolvido por um morador (sobras do que retirou). */
    RETURNED,
    /** Dado por alguém de fora (um jogador, por exemplo). */
    DONATED,
    /** Levado por alguém de fora sem permissão. */
    STOLEN,
    /** Mudança feita por um administrador. */
    /** Feito numa estação ou à mão a partir de outros itens (tábua, vidro, porta...). */
    CRAFTED,
    /** Levado do estoque para o canteiro de uma obra (ou instalado como estação). */
    BUILT,
    /** Queimado como combustível de fornalha. */
    FUEL,
    /** Levado por uma tropa inimiga que venceu um ataque. */
    PLUNDERED,
    /** Saque trazido para casa por uma tropa que venceu. */
    LOOT,
    ADMIN,
    /** Trocado com um comerciante de fora: entra o que ele vendeu, sai o que a vila deu em pagamento. */
    TRADED,
    /** Sobra de matéria-prima jogada fora para abrir espaço no depósito cheio (pedregulho de mais, terra...). */
    DISCARDED;

    public static final Codec<StockReason> CODEC = Codecs.enumCodec(StockReason.class);
}
