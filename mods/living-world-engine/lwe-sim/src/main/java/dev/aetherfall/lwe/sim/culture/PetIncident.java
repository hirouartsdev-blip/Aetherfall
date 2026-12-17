package dev.aetherfall.lwe.sim.culture;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.UUID;

/**
 * Um acontecimento de verdade com o bicho de estimação de um jogador perto de uma aldeia com ogros (o gato do jogador
 * morreu ali). Só com um destes registrado o ogro pode ter a conversa do gato: o mod nunca inventa morte nem sumiço.
 * Os ogros nunca atacam bicho de estimação; a causa real fica guardada em {@code cause}.
 *
 * @param kind  espécie do bicho ({@code cat}, {@code wolf}, ...)
 * @param name  nome dado pelo jogador (vazio se não tinha)
 * @param cause causa real da morte, como o jogo descreve (para o registro e para o /lwe ogres status)
 */
public record PetIncident(UUID owner, UUID settlement, String kind, String name, String cause, long day, boolean told) {
    public static final Codec<PetIncident> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("owner").forGetter(PetIncident::owner),
            Codecs.UUID_CODEC.fieldOf("settlement").forGetter(PetIncident::settlement),
            Codec.STRING.fieldOf("kind").forGetter(PetIncident::kind),
            Codec.STRING.optionalFieldOf("name", "").forGetter(PetIncident::name),
            Codec.STRING.optionalFieldOf("cause", "").forGetter(PetIncident::cause),
            Codec.LONG.fieldOf("day").forGetter(PetIncident::day),
            Codec.BOOL.optionalFieldOf("told", false).forGetter(PetIncident::told)
    ).apply(i, PetIncident::new));

    public PetIncident asTold() {
        return new PetIncident(owner, settlement, kind, name, cause, day, true);
    }

    /** A conversa do gato só existe para gato. */
    public boolean isCat() {
        return kind.equals("cat");
    }
}
