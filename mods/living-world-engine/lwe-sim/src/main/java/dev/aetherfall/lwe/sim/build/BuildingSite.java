package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Onde a construção fica. */
public enum BuildingSite {
    /** Num lote aplainado da vila (o normal). */
    SURFACE,
    /**
     * Escavada numa encosta ou na entrada de uma caverna perto da vila (toca dos Goblins e Ogros): o lote
     * fica num dos lugares de pedra exposta do levantamento, o terreno não é aplainado e a casa entra na rocha.
     */
    HILLSIDE;

    public static final Codec<BuildingSite> CODEC = Codecs.enumCodec(BuildingSite.class);
}
