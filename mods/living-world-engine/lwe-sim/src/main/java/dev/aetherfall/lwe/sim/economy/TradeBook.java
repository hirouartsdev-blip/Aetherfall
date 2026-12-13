package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Última visita de comerciante a cada vila. Vai para o save. */
public final class TradeBook {
    /** Uma visita: quando, de qual vila veio, o que a vila comprou e o que deu em troca. */
    public record Visit(UUID settlement, long tick, UUID from, Map<Key, Integer> bought, Map<Key, Integer> paid) {
        public static final Codec<Visit> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Visit::settlement),
                Codec.LONG.fieldOf("tick").forGetter(Visit::tick),
                Codecs.UUID_CODEC.fieldOf("from").forGetter(Visit::from),
                Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("bought", Map.of()).forGetter(Visit::bought),
                Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("paid", Map.of()).forGetter(Visit::paid)
        ).apply(i, Visit::new));
    }

    public static final Codec<TradeBook> CODEC = Visit.CODEC.listOf().xmap(list -> {
        TradeBook b = new TradeBook();
        list.forEach(v -> b.last.put(v.settlement(), v));
        return b;
    }, b -> List.copyOf(b.last.values()));

    private final Map<UUID, Visit> last = new HashMap<>();

    public Optional<Visit> last(UUID settlement) { return Optional.ofNullable(last.get(settlement)); }
    public void record(Visit v) { last.put(v.settlement(), v); }
    public void forget(UUID settlement) { last.remove(settlement); }
}
