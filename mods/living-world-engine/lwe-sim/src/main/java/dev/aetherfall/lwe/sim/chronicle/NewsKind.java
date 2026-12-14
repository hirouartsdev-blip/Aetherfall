package dev.aetherfall.lwe.sim.chronicle;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/**
 * Tipos de acontecimento da crônica. A importância padrão diz quão longe a notícia viaja
 * (1 = só os vizinhos ficam sabendo; 3 = a região inteira comenta).
 */
public enum NewsKind {
    FOUNDED(2),
    RESETTLED(2),
    ABANDONED(2),
    BUILT(1),
    TIER_UP(2),
    TIER_DOWN(2),
    FAMINE(2),
    MIGRANTS(1),
    ATTACKED(3),
    RAID(2),
    WAR(3),
    PEACE(3),
    LEADER_DIED(2),
    NEW_LEADER(2),
    BIRTH(1),
    TRADE_ROUTE(1),
    SHIP(2),
    SHIP_LOST(3),
    EXPEDITION(1),
    MONSTERS(1),
    PLAYER(2),
    DISCOVERY(2),
    OTHER(1);

    public static final Codec<NewsKind> CODEC = Codecs.enumCodec(NewsKind.class);

    private final int importance;

    NewsKind(int importance) {
        this.importance = importance;
    }

    public int importance() {
        return importance;
    }
}
