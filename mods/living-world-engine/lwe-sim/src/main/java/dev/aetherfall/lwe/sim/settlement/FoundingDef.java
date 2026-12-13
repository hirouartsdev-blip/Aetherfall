package dev.aetherfall.lwe.sim.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Um tipo de povoado que surge sozinho no mundo (arquivo em {@code founding/}): de que facção, com quem, em que
 * biomas e com que comida para os primeiros dias.
 *
 * @param biomes   biomas onde pode surgir: id ("minecraft:plains") ou tag ("#minecraft:is_forest")
 * @param weight   chance relativa entre os tipos que servem para o lugar
 * @param members  quem chega: espécie, ofício e quantos
 * @param names    nomes possíveis; o mundo acrescenta um número se o nome já existir
 * @param provision comida que trazem; {@code provisionDays} dias para todos
 */
public record FoundingDef(Key id, Key faction, List<String> biomes, int weight, List<Member> members,
                          List<String> names, Key provision, int provisionDays) {
    public record Member(Key species, Key profession, int count) {
        public static final Codec<Member> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("species").forGetter(Member::species),
                Key.CODEC.fieldOf("profession").forGetter(Member::profession),
                Codec.intRange(1, 64).optionalFieldOf("count", 1).forGetter(Member::count)
        ).apply(i, Member::new));
    }

    public static final Codec<FoundingDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(FoundingDef::id),
            Key.CODEC.fieldOf("faction").forGetter(FoundingDef::faction),
            Codec.STRING.listOf().fieldOf("biomes").forGetter(FoundingDef::biomes),
            Codec.intRange(0, 1000).optionalFieldOf("weight", 10).forGetter(FoundingDef::weight),
            Member.CODEC.listOf().fieldOf("members").forGetter(FoundingDef::members),
            Codec.STRING.listOf().optionalFieldOf("names", List.of("Povoado")).forGetter(FoundingDef::names),
            Key.CODEC.optionalFieldOf("provision", new Key("minecraft", "bread")).forGetter(FoundingDef::provision),
            Codec.intRange(1, 120).optionalFieldOf("provision_days", 10).forGetter(FoundingDef::provisionDays)
    ).apply(i, FoundingDef::new));

    public int size() {
        return members.stream().mapToInt(Member::count).sum();
    }
}
