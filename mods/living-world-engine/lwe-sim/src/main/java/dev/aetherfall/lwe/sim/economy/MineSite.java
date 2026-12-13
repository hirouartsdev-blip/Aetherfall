package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.Map;

/**
 * Um lugar para minerar achado no levantamento: pedra exposta (encosta, paredão, entrada de caverna)
 * onde dá para chegar andando e cavar.
 *
 * @param at    ponto de chegada (no chão, ao lado da pedra exposta)
 * @param faces quantos blocos de pedra expostos foram vistos ali
 * @param ores  id de {@link GatherDef} minerado (carvão, ferro...) → blocos de minério vistos ali
 */
public record MineSite(Location at, int faces, Map<Key, Integer> ores) {
    public static final Codec<MineSite> CODEC = RecordCodecBuilder.create(i -> i.group(
            Location.CODEC.fieldOf("at").forGetter(MineSite::at),
            Codec.INT.fieldOf("faces").forGetter(MineSite::faces),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("ores", Map.of()).forGetter(MineSite::ores)
    ).apply(i, MineSite::new));

    public MineSite {
        ores = Map.copyOf(ores);
    }

    public int ore(Key id) {
        return ores.getOrDefault(id, 0);
    }

    /** Quanto vale ir lá: pedra exposta conta, minério conta bem mais. */
    public float score() {
        int o = 0;
        for (int v : ores.values()) o += v;
        return faces + o * 6f;
    }
}
