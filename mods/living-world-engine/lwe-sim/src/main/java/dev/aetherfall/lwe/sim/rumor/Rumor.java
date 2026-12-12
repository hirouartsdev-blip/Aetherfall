package dev.aetherfall.lwe.sim.rumor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.Optional;
import java.util.UUID;

/**
 * Um fato que pode ser contado: "o ator fez tal coisa à vítima". O fato em si é imutável;
 * quem o conhece guarda a própria versão, com fidelidade e número de saltos
 * ({@link RumorKnowledge}).
 *
 * @param victimFaction    facção da vítima no momento do fato (para saber a quem interessa)
 * @param victimSettlement assentamento da vítima no momento do fato
 */
public record Rumor(UUID id, Deed deed, Subject actor, Subject victim, Optional<Key> victimFaction,
                   Optional<UUID> victimSettlement, long tick, Optional<Location> where, float intensity) {
    public static final Codec<Rumor> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Rumor::id),
            Deed.CODEC.fieldOf("deed").forGetter(Rumor::deed),
            Subject.CODEC.fieldOf("actor").forGetter(Rumor::actor),
            Subject.CODEC.fieldOf("victim").forGetter(Rumor::victim),
            Key.CODEC.optionalFieldOf("victim_faction").forGetter(Rumor::victimFaction),
            Codecs.UUID_CODEC.optionalFieldOf("victim_settlement").forGetter(Rumor::victimSettlement),
            Codec.LONG.fieldOf("tick").forGetter(Rumor::tick),
            Location.CODEC.optionalFieldOf("where").forGetter(Rumor::where),
            Codec.floatRange(0f, 2f).fieldOf("intensity").forGetter(Rumor::intensity)
    ).apply(i, Rumor::new));
}
