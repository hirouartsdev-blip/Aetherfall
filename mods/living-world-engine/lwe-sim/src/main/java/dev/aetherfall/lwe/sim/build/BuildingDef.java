package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Uma construção do catálogo, lida do datapack ({@code data/<ns>/livingworld/buildings/*.json}).
 *
 * @param template estrutura do jogo usada como planta
 * @param builders espécies que sabem erguê-la (vazio: todas)
 * @param priority ordem de preferência entre construções da mesma função (menor primeiro)
 */
public record BuildingDef(Key id, BuildingFunction function, Key template, List<Key> builders, int priority) {
    public static final Codec<BuildingDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(BuildingDef::id),
            BuildingFunction.CODEC.fieldOf("function").forGetter(BuildingDef::function),
            Key.CODEC.fieldOf("template").forGetter(BuildingDef::template),
            Key.CODEC.listOf().optionalFieldOf("builders", List.of()).forGetter(BuildingDef::builders),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(BuildingDef::priority)
    ).apply(i, BuildingDef::new));

    public BuildingDef {
        builders = List.copyOf(builders);
    }

    public boolean builtBy(Key species) {
        return builders.isEmpty() || builders.contains(species);
    }
}
