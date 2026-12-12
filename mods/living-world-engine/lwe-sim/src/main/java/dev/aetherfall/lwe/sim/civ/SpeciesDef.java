package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Espécie: biologia e tendências. Não define a qual facção alguém pertence (regra 3).
 *
 * @param sentient     falso para criaturas instintivas (zumbis, aranhas…), que ficam fora de
 *                     diplomacia, economia e memória
 * @param lifespanDays expectativa de vida em dias de jogo
 * @param inclinations tendências de personalidade; traços ausentes usam {@link Inclination#NEUTRAL}
 * @param professions  profissões que a espécie pode exercer
 * @param body         tipo de entidade usado como corpo quando a Persona é materializada
 * @param carrySlots   quantas pilhas de itens um indivíduo consegue carregar
 */
public record SpeciesDef(Key id, boolean sentient, int lifespanDays, Map<Trait, Inclination> inclinations,
                         List<Key> professions, Optional<Key> body, int carrySlots) {
    public static final Codec<SpeciesDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(SpeciesDef::id),
            Codec.BOOL.optionalFieldOf("sentient", true).forGetter(SpeciesDef::sentient),
            Codec.intRange(1, 1_000_000).optionalFieldOf("lifespan_days", 400).forGetter(SpeciesDef::lifespanDays),
            Codec.unboundedMap(Trait.CODEC, Inclination.CODEC).optionalFieldOf("inclinations", Map.of()).forGetter(SpeciesDef::inclinations),
            Key.CODEC.listOf().optionalFieldOf("professions", List.of()).forGetter(SpeciesDef::professions),
            Key.CODEC.optionalFieldOf("body").forGetter(SpeciesDef::body),
            Codec.intRange(0, 256).optionalFieldOf("carry_slots", 9).forGetter(SpeciesDef::carrySlots)
    ).apply(i, SpeciesDef::new));

    public SpeciesDef {
        inclinations = Map.copyOf(inclinations);
        professions = List.copyOf(professions);
    }

    public Inclination inclination(Trait trait) {
        return inclinations.getOrDefault(trait, Inclination.NEUTRAL);
    }
}
