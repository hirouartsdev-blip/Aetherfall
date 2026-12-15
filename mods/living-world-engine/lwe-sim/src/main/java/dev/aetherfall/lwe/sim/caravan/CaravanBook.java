package dev.aetherfall.lwe.sim.caravan;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Caravanas e patrulhas na estrada, o último dia em que cada vila mandou caravana e a carga perdida em emboscadas
 * (que uma patrulha pode recolher). Vai para o save.
 */
public final class CaravanBook {
    /** Carga largada na estrada depois de uma emboscada de monstros ou bandidos. */
    public record Spill(UUID home, Location where, Map<Key, Integer> items, long tick, String foe) {
        static final Codec<Spill> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("home").forGetter(Spill::home),
                Location.CODEC.fieldOf("where").forGetter(Spill::where),
                Codec.unboundedMap(Key.CODEC, Codec.INT).fieldOf("items").forGetter(Spill::items),
                Codec.LONG.fieldOf("tick").forGetter(Spill::tick),
                Codec.STRING.optionalFieldOf("foe", "").forGetter(Spill::foe)
        ).apply(i, Spill::new));
    }

    private record Last(UUID settlement, long tick) {
        static final Codec<Last> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("s").forGetter(Last::settlement),
                Codec.LONG.fieldOf("t").forGetter(Last::tick)
        ).apply(i, Last::new));
    }

    public static final Codec<CaravanBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Caravan.CODEC.listOf().optionalFieldOf("road", List.of()).forGetter(b -> List.copyOf(b.all.values())),
            Last.CODEC.listOf().optionalFieldOf("last", List.of()).forGetter(b -> b.last.entrySet().stream()
                    .map(e -> new Last(e.getKey(), e.getValue())).toList()),
            Spill.CODEC.listOf().optionalFieldOf("spills", List.of()).forGetter(b -> List.copyOf(b.spills))
    ).apply(i, (road, last, spills) -> {
        CaravanBook b = new CaravanBook();
        road.forEach(b::add);
        last.forEach(l -> b.last.put(l.settlement, l.tick));
        b.spills.addAll(spills);
        return b;
    }));

    private final Map<UUID, Caravan> all = new LinkedHashMap<>();
    private final Map<UUID, UUID> ofMember = new HashMap<>();
    private final Map<UUID, Long> last = new HashMap<>();
    private final List<Spill> spills = new ArrayList<>();

    public void add(Caravan c) {
        all.put(c.id(), c);
        for (UUID m : c.members()) ofMember.put(m, c.id());
    }

    public void remove(Caravan c) {
        all.remove(c.id());
        for (UUID m : c.members()) ofMember.remove(m, c.id());
    }

    public void dropMember(Caravan c, UUID persona) {
        c.removeMember(persona);
        ofMember.remove(persona, c.id());
    }

    public Collection<Caravan> all() { return new ArrayList<>(all.values()); }
    public int size() { return all.size(); }
    public Optional<Caravan> get(UUID id) { return Optional.ofNullable(all.get(id)); }

    public Optional<Caravan> of(UUID persona) {
        UUID c = ofMember.get(persona);
        return c == null ? Optional.empty() : Optional.ofNullable(all.get(c));
    }

    public List<Caravan> from(UUID home) {
        return all.values().stream().filter(c -> c.home().equals(home)).toList();
    }

    public Optional<Long> lastDeparture(UUID settlement) { return Optional.ofNullable(last.get(settlement)); }
    public void departed(UUID settlement, long tick) { last.put(settlement, tick); }

    public List<Spill> spills() { return List.copyOf(spills); }
    public void spill(Spill s) {
        spills.add(s);
        while (spills.size() > 64) spills.remove(0);
    }
    public void removeSpill(Spill s) { spills.remove(s); }
}
