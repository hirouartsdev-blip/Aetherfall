package dev.aetherfall.lwe.sim.explore;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Expedições de exploração em andamento e os lugares que cada povoado conhece. Vai para o save. */
public final class ExplorationBook {
    /** Uma expedição: quem foi, para onde, e quando volta. */
    public record Trip(UUID id, UUID home, List<UUID> members, Location target, long depart, long back) {
        static final Codec<Trip> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("id").forGetter(Trip::id),
                Codecs.UUID_CODEC.fieldOf("home").forGetter(Trip::home),
                Codecs.UUID_CODEC.listOf().fieldOf("members").forGetter(Trip::members),
                Location.CODEC.fieldOf("target").forGetter(Trip::target),
                Codec.LONG.fieldOf("depart").forGetter(Trip::depart),
                Codec.LONG.fieldOf("back").forGetter(Trip::back)
        ).apply(i, Trip::new));

        public Trip {
            members = List.copyOf(members);
        }
    }

    /** Um lugar que o povoado conhece: "a casa de Igor", "ruínas antigas". */
    public record Place(String kind, String name, Location at, Optional<UUID> owner, long found) {
        static final Codec<Place> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("kind").forGetter(Place::kind),
                Codec.STRING.fieldOf("name").forGetter(Place::name),
                Location.CODEC.fieldOf("at").forGetter(Place::at),
                Codecs.UUID_CODEC.optionalFieldOf("owner").forGetter(Place::owner),
                Codec.LONG.fieldOf("found").forGetter(Place::found)
        ).apply(i, Place::new));
    }

    public static final Codec<ExplorationBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Trip.CODEC.listOf().optionalFieldOf("trips", List.of()).forGetter(b -> List.copyOf(b.trips.values())),
            Codec.unboundedMap(Codecs.UUID_CODEC, Place.CODEC.listOf()).optionalFieldOf("places", Map.of())
                    .forGetter(b -> Map.copyOf(b.places)),
            Codec.unboundedMap(Codecs.UUID_CODEC, Codec.LONG).optionalFieldOf("last", Map.of()).forGetter(b -> Map.copyOf(b.last))
    ).apply(i, (t, p, l) -> {
        ExplorationBook b = new ExplorationBook();
        for (Trip x : t) b.trips.put(x.id(), x);
        p.forEach((k, v) -> b.places.put(k, new ArrayList<>(v)));
        b.last.putAll(l);
        return b;
    }));

    /** Lugares guardados por povoado, no máximo. */
    public static final int MAX_PLACES = 24;

    private final Map<UUID, Trip> trips = new LinkedHashMap<>();
    private final Map<UUID, List<Place>> places = new LinkedHashMap<>();
    private final Map<UUID, Long> last = new LinkedHashMap<>();

    public List<Trip> trips() {
        return List.copyOf(trips.values());
    }

    void add(Trip t) {
        trips.put(t.id(), t);
        last.put(t.home(), t.depart());
    }

    void remove(UUID id) {
        trips.remove(id);
    }

    public Optional<Trip> tripOf(UUID persona) {
        for (Trip t : trips.values()) if (t.members().contains(persona)) return Optional.of(t);
        return Optional.empty();
    }

    public Optional<Trip> tripFrom(UUID home) {
        for (Trip t : trips.values()) if (t.home().equals(home)) return Optional.of(t);
        return Optional.empty();
    }

    /** Quando o povoado mandou a última expedição. */
    public Optional<Long> lastFrom(UUID home) {
        return Optional.ofNullable(last.get(home));
    }

    public List<Place> placesOf(UUID settlement) {
        return Collections.unmodifiableList(places.getOrDefault(settlement, List.of()));
    }

    /** Guarda um lugar; se já conhecia (mesmo dono, ou mesmo nome perto), só atualiza. */
    void remember(UUID settlement, Place p) {
        List<Place> list = places.computeIfAbsent(settlement, k -> new ArrayList<>());
        list.removeIf(x -> p.owner().isPresent() ? p.owner().equals(x.owner()) && x.kind().equals(p.kind())
                : x.name().equals(p.name()) && x.at().horizontalDistance(p.at()) < 64);
        list.add(p);
        while (list.size() > MAX_PLACES) list.remove(0);
    }
}
