package dev.aetherfall.lwe.sim.rumor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Alguém levando notícias de um assentamento a outro: comerciante, caravana ou mensageiro.
 * As notícias só chegam no tick de chegada, calculado pela distância e pela velocidade.
 *
 * @param carrier a Persona que viaja, se houver; se ela morrer no caminho, as notícias se perdem
 */
public record Courier(UUID id, Kind kind, UUID from, UUID to, long depart, long arrive,
                      List<RumorKnowledge> cargo, Optional<UUID> carrier) {
    public enum Kind { TRADER, CARAVAN, MESSENGER, TRAVELER }

    public static final Codec<Courier> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Courier::id),
            Codecs.enumCodec(Kind.class).fieldOf("kind").forGetter(Courier::kind),
            Codecs.UUID_CODEC.fieldOf("from").forGetter(Courier::from),
            Codecs.UUID_CODEC.fieldOf("to").forGetter(Courier::to),
            Codec.LONG.fieldOf("depart").forGetter(Courier::depart),
            Codec.LONG.fieldOf("arrive").forGetter(Courier::arrive),
            RumorKnowledge.CODEC.listOf().fieldOf("cargo").forGetter(Courier::cargo),
            Codecs.UUID_CODEC.optionalFieldOf("carrier").forGetter(Courier::carrier)
    ).apply(i, Courier::new));

    public Courier {
        cargo = List.copyOf(cargo);
    }
}
