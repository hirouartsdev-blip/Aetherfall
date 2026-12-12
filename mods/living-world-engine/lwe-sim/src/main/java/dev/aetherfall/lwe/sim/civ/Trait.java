package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Traços de personalidade. Cada um vai de 0 a 1. */
public enum Trait {
    /** Enfrenta o perigo em vez de fugir. */
    COURAGE,
    /** Aproxima-se do desconhecido, conversa com estranhos. */
    CURIOSITY,
    /** Obedece à facção mesmo contra a própria opinião. */
    LOYALTY,
    /** Prefere resolver pela força. */
    AGGRESSION,
    /** Conversa e espalha notícias com frequência. */
    SOCIABILITY,
    /** Rancor: quão devagar esquece o que fizeram de ruim. */
    GRUDGE,
    /** Empatia: facilidade de ajudar e de perdoar. */
    EMPATHY;

    public static final Codec<Trait> CODEC = Codecs.enumCodec(Trait.class);
}
