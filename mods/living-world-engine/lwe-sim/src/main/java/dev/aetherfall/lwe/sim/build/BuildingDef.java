package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Uma construção que as sociedades sabem erguer, lida dos datapacks
 * ({@code data/<ns>/livingworld/buildings/<nome>.json}).
 *
 * @param id        identificador
 * @param function  para que serve
 * @param template  estrutura em blocos ({@code minecraft:village/plains/houses/plains_small_house_1})
 * @param builders  espécies que constroem este prédio (vazio = qualquer uma)
 * @param priority  desempate entre prédios da mesma função (maior = preferido)
 */
public record BuildingDef(Key id, BuildingFunction function, Key template, List<Key> builders, int priority) {
    public static final Codec<BuildingDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(BuildingDef::id),
            BuildingFunction.CODEC.fieldOf("function").forGetter(BuildingDef::function),
            Key.CODEC.fieldOf("template").forGetter(BuildingDef::template),
            Key.CODEC.listOf().optionalFieldOf("builders", List.of()).forGetter(BuildingDef::builders),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(BuildingDef::priority)
    ).apply(i, BuildingDef::new));

    public boolean builtBy(Key species) {
        return builders.isEmpty() || builders.contains(species);
    }
}
