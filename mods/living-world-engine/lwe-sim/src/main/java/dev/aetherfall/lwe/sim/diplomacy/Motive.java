package dev.aetherfall.lwe.sim.diplomacy;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Motivo de uma queixa entre povos. Toda guerra tem um destes registrado. */
public enum Motive {
    /** As terras das duas vilas se encostam. */
    TERRITORY("disputa de território"),
    /** Atacaram uma caravana nossa. */
    CARAVAN_ATTACKED("ataque a caravana"),
    /** Atacaram uma vila nossa. */
    RAID("ataque a vila"),
    /** Mataram gente nossa fora de guerra. */
    MURDER("assassinato"),
    /** São aliados de quem está em guerra conosco. */
    ALLY_OF_ENEMY("aliança com o inimigo"),
    /** Fome: saque por necessidade (motivo de quem ataca). */
    FAMINE("fome"),
    /** Mataram nosso emissário ou quebraram uma trégua. */
    BROKEN_TRUCE("trégua quebrada"),
    /** Ordem de um administrador. */
    ADMIN("ordem do administrador");

    public static final Codec<Motive> CODEC = Codecs.enumCodec(Motive.class);

    public final String label;

    Motive(String label) { this.label = label; }
}
