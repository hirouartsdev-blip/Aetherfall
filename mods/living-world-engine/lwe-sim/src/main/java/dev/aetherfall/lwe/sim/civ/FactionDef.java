package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;
import java.util.Optional;

/**
 * Facção: organização social. Pode ter membros de várias espécies (Goblins trabalhando para
 * Pillagers, Ogros vivendo com Goblins).
 *
 * @param civilization    civilização a que pertence, se houver (uma facção pode ser independente)
 * @param allowedSpecies  espécies aceitas como membros; vazio = qualquer espécie consciente
 * @param ranks           hierarquia, do mais baixo ao mais alto
 * @param values          valores que pesam nas decisões coletivas
 */
public record FactionDef(Key id, String name, Optional<Key> civilization, List<Key> allowedSpecies,
                         List<Key> ranks, FactionValues values) {
    public static final Codec<FactionDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(FactionDef::id),
            Codec.STRING.fieldOf("name").forGetter(FactionDef::name),
            Key.CODEC.optionalFieldOf("civilization").forGetter(FactionDef::civilization),
            Key.CODEC.listOf().optionalFieldOf("allowed_species", List.of()).forGetter(FactionDef::allowedSpecies),
            Key.CODEC.listOf().optionalFieldOf("ranks", List.of()).forGetter(FactionDef::ranks),
            FactionValues.CODEC.optionalFieldOf("values", FactionValues.DEFAULT).forGetter(FactionDef::values)
    ).apply(i, FactionDef::new));

    public FactionDef {
        allowedSpecies = List.copyOf(allowedSpecies);
        ranks = List.copyOf(ranks);
    }

    public boolean accepts(Key species) {
        return allowedSpecies.isEmpty() || allowedSpecies.contains(species);
    }
}
