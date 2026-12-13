package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Para que serve uma construção na sociedade. */
public enum BuildingFunction {
    /** Moradia: as camas viram vagas de morador. */
    HOUSING,
    /** Depósito: aumenta o estoque da aldeia. */
    STORAGE,
    /** Oficina: estações de trabalho (bancada, fornalha, bigorna...). */
    WORKSHOP,
    /** Lavoura construída (canteiros reais). */
    FARM,
    /** Cercado ou estábulo para os animais. */
    PEN,
    /** Torre de vigia: alcance de alerta. */
    WATCHTOWER,
    /** Quartel: abriga soldados. */
    BARRACKS,
    /** Prisão. */
    PRISON,
    /** Mercado e bancas. */
    MARKET,
    /** Templo, biblioteca: conhecimento e magia. */
    TEMPLE,
    LIBRARY,
    /** Poço: água. */
    WELL;

    public static final Codec<BuildingFunction> CODEC = Codecs.enumCodec(BuildingFunction.class);
}
