package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.Map;

/**
 * Levantamento da região de um assentamento: quantos blocos de cada recurso e quantos animais
 * selvagens de cada tipo foram vistos em volta. Só é feito com os chunks já carregados (nunca força
 * carregamento) e fica salvo; enquanto ninguém passa por perto, vale o último levantamento.
 *
 * @param at            tick do levantamento ({@code -1} = nunca feito)
 * @param resources     id de {@link GatherDef} → blocos estimados
 * @param animals       id da criatura → quantidade vista
 * @param chunks        quantos chunks entraram na amostra
 * @param far           id de {@link GatherDef} → blocos achados fora do assentamento, até o alcance do recurso
 * @param mines         lugares bons para minerar (encostas, paredões, entradas de caverna), do melhor para o pior
 */
public record Survey(long at, Map<Key, Integer> resources, Map<Key, Integer> animals, int chunks, Map<Key, Integer> far,
                     java.util.List<MineSite> mines) {
    public static final Survey NONE = new Survey(-1, Map.of(), Map.of(), 0, Map.of(), java.util.List.of());

    /** Quanto rende o que fica longe, comparado ao que está dentro do assentamento (tempo de caminhada). */
    public static final float FAR_YIELD = 0.5f;

    public Survey(long at, Map<Key, Integer> resources, Map<Key, Integer> animals, int chunks) {
        this(at, resources, animals, chunks, Map.of());
    }

    public Survey(long at, Map<Key, Integer> resources, Map<Key, Integer> animals, int chunks, Map<Key, Integer> far) {
        this(at, resources, animals, chunks, far, java.util.List.of());
    }

    public static final Codec<Survey> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("at").forGetter(Survey::at),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("resources", Map.of()).forGetter(Survey::resources),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("animals", Map.of()).forGetter(Survey::animals),
            Codec.INT.optionalFieldOf("chunks", 0).forGetter(Survey::chunks),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("far", Map.of()).forGetter(Survey::far),
            MineSite.CODEC.listOf().optionalFieldOf("mines", java.util.List.of()).forGetter(Survey::mines)
    ).apply(i, Survey::new));

    public Survey {
        resources = Map.copyOf(resources);
        animals = Map.copyOf(animals);
        far = Map.copyOf(far);
        mines = java.util.List.copyOf(mines);
    }

    public boolean done() { return at >= 0; }
    public int resource(Key id) { return resources.getOrDefault(id, 0); }
    public int far(Key id) { return far.getOrDefault(id, 0); }
    public int animal(Key id) { return animals.getOrDefault(id, 0); }
}
