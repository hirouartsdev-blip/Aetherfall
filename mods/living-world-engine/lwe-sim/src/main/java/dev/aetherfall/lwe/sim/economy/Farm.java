package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A parte agrícola de um assentamento: lavouras, cercados e onde se cozinha.
 * Hoje é a versão abstrata (números); a Fase 4 liga cada lavoura e cercado a blocos no mundo.
 */
public final class Farm {
    public static final Codec<Farm> CODEC = RecordCodecBuilder.create(i -> i.group(
            Field.CODEC.listOf().optionalFieldOf("fields", List.of()).forGetter(f -> List.copyOf(f.fields)),
            Herd.CODEC.listOf().optionalFieldOf("herds", List.of()).forGetter(f -> List.copyOf(f.herds.values())),
            Key.CODEC.listOf().optionalFieldOf("stations", List.of()).forGetter(f -> List.copyOf(f.stations)),
            Codec.LONG.optionalFieldOf("taken_day", -1L).forGetter(f -> f.takenDay),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("taken", Map.of()).forGetter(f -> Map.copyOf(f.taken))
    ).apply(i, Farm::new));

    /** O que todo acampamento tem desde o primeiro dia: uma fogueira e uma bancada improvisada. */
    public static final List<Key> CAMP_STATIONS = List.of(new Key("minecraft", "campfire"), new Key("minecraft", "crafting_table"));

    private final List<Field> fields;
    private final Map<Key, Herd> herds = new LinkedHashMap<>();
    private final Set<Key> stations;
    /** Quanto de cada recurso com reposição limitada (madeira) já saiu da região no dia {@link #takenDay}. */
    private long takenDay;
    private final Map<Key, Integer> taken = new LinkedHashMap<>();

    public Farm(List<Field> fields, List<Herd> herds, List<Key> stations) {
        this(fields, herds, stations, -1L, Map.of());
    }

    private Farm(List<Field> fields, List<Herd> herds, List<Key> stations, long takenDay, Map<Key, Integer> taken) {
        this.fields = new ArrayList<>(fields);
        for (Herd h : herds) this.herds.put(h.animal(), h);
        this.stations = new LinkedHashSet<>(stations);
        this.takenDay = takenDay;
        this.taken.putAll(taken);
    }

    /** Quanto de {@code resource} já foi tirado da região no dia {@code day}. */
    public int takenOn(long day, Key resource) {
        return day == takenDay ? taken.getOrDefault(resource, 0) : 0;
    }

    /** Registra o que foi tirado da região hoje (zera a conta quando o dia muda). */
    public void take(long day, Key resource, int amount) {
        if (day != takenDay) { taken.clear(); takenDay = day; }
        taken.merge(resource, amount, Integer::sum);
    }

    public static Farm camp() {
        return new Farm(List.of(), List.of(), CAMP_STATIONS);
    }

    public List<Field> fields() { return Collections.unmodifiableList(fields); }
    public Collection<Herd> herds() { return Collections.unmodifiableCollection(herds.values()); }
    public Optional<Herd> herd(Key animal) { return Optional.ofNullable(herds.get(animal)); }
    public Set<Key> stations() { return Collections.unmodifiableSet(stations); }

    public int totalPlots() {
        int n = 0;
        for (Field f : fields) n += f.plots();
        return n;
    }

    public Field addField(Field f) {
        fields.add(f);
        return f;
    }

    public Herd herdOrCreate(Key animal) {
        return herds.computeIfAbsent(animal, a -> Herd.empty(a, 0));
    }

    public void addStation(Key station) { stations.add(station); }
}
