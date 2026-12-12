package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Estados diplomáticos entre civilizações (seção 9 da especificação). */
public enum DiplomaticStatus {
    ALLIED,
    NEUTRAL,
    NEGOTIATING,
    TRUCE,
    TRADE_DISPUTE,
    HOSTILE,
    WAR;

    public static final Codec<DiplomaticStatus> CODEC = Codecs.enumCodec(DiplomaticStatus.class);

    public boolean isHostile() {
        return this == HOSTILE || this == WAR;
    }
}
