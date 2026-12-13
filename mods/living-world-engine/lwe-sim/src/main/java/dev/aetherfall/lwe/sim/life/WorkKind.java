package dev.aetherfall.lwe.sim.life;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.persist.Codecs;

/** Que tipo de trabalho a profissão faz durante {@link Activity#WORK}. */
public enum WorkKind {
    /** Coleta recursos em volta do assentamento e leva ao depósito. */
    GATHER,
    /** Planta, cuida e colhe as lavouras. */
    FARM,
    /** Captura, cria, procria e abate animais dos cercados. */
    HERD,
    /** Pesca na beira da água (lago, rio, mar) com vara de pescar. */
    FISH,
    /** Prepara comida (fogueira, defumador, panela...). */
    COOK,
    /** Transporta carga entre depósitos e obras. */
    HAUL,
    /** Constrói e repara prédios com materiais do depósito. */
    BUILD,
    /** Fabrica e conserta equipamentos numa oficina. */
    CRAFT,
    /** Negocia com outros assentamentos e com jogadores. */
    TRADE,
    /** Estuda magia na biblioteca (magos). */
    STUDY,
    /** Patrulha o assentamento e enfrenta ameaças. */
    PATROL,
    /** Comanda: decide prioridades do assentamento. */
    LEAD;

    public static final Codec<WorkKind> CODEC = Codecs.enumCodec(WorkKind.class);
}
