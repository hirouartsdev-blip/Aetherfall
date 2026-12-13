package dev.aetherfall.lwe.sim.work;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Um grupo que saiu de casa para minerar: 2 ou 3 trabalhadores e, se a vila tem gente armada de
 * sobra, um guarda de escolta. Os membros continuam morando em casa; enquanto o grupo existe, a
 * rotina deles é ir, minerar e voltar, de dia ou de noite.
 */
public final class Expedition {
    public enum Phase {
        GO, WORK, RETURN;

        public static final Codec<Phase> CODEC = Codecs.enumCodec(Phase.class);
    }

    public static final Codec<Expedition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Expedition::id),
            Codecs.UUID_CODEC.fieldOf("home").forGetter(Expedition::home),
            Codecs.UUID_CODEC.listOf().fieldOf("workers").forGetter(e -> List.copyOf(e.workers)),
            Codecs.UUID_CODEC.listOf().optionalFieldOf("escorts", List.of()).forGetter(e -> List.copyOf(e.escorts)),
            Location.CODEC.fieldOf("site").forGetter(Expedition::site),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("ores", Map.of()).forGetter(e -> e.ores),
            Phase.CODEC.fieldOf("phase").forGetter(Expedition::phase),
            Location.CODEC.fieldOf("pos").forGetter(Expedition::position),
            Codec.LONG.fieldOf("since").forGetter(Expedition::since),
            Codec.LONG.optionalFieldOf("moved", 0L).forGetter(Expedition::moved),
            Codec.FLOAT.optionalFieldOf("worked", 0f).forGetter(Expedition::worked),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("haul", Map.of()).forGetter(e -> e.haul)
    ).apply(i, (id, home, workers, escorts, site, ores, phase, pos, since, moved, worked, haul) -> {
        Expedition e = new Expedition(id, home, workers, escorts, site, ores, pos, since);
        e.phase = phase;
        e.moved = moved;
        e.worked = worked;
        e.haul.putAll(haul);
        return e;
    }));

    private final UUID id, home;
    private final List<UUID> workers, escorts;
    private final Location site;
    private final Map<Key, Integer> ores;
    private Phase phase = Phase.GO;
    private Location position;
    private long since, moved;
    /** Horas de mineração já feitas (em números ou com corpos). */
    private float worked;
    private final Map<Key, Integer> haul = new TreeMap<>();

    public Expedition(UUID id, UUID home, List<UUID> workers, List<UUID> escorts, Location site, Map<Key, Integer> ores,
                      Location position, long since) {
        this.id = id;
        this.home = home;
        this.workers = new ArrayList<>(workers);
        this.escorts = new ArrayList<>(escorts);
        this.site = site;
        this.ores = Map.copyOf(ores);
        this.position = position;
        this.since = since;
        this.moved = since;
    }

    public UUID id() { return id; }
    public UUID home() { return home; }
    public List<UUID> workers() { return Collections.unmodifiableList(workers); }
    public List<UUID> escorts() { return Collections.unmodifiableList(escorts); }
    public Location site() { return site; }
    public Map<Key, Integer> ores() { return ores; }
    public Phase phase() { return phase; }
    public Location position() { return position; }
    public long since() { return since; }
    public long moved() { return moved; }
    public float worked() { return worked; }
    public Map<Key, Integer> haul() { return Collections.unmodifiableMap(haul); }

    public List<UUID> members() {
        List<UUID> all = new ArrayList<>(workers);
        all.addAll(escorts);
        return all;
    }

    public int carried() {
        int n = 0;
        for (int v : haul.values()) n += v;
        return n;
    }

    public void setPhase(Phase phase, long now) {
        this.phase = phase;
        this.since = now;
    }

    public void setPosition(Location position, long now) {
        this.position = position;
        this.moved = now;
    }

    public void addWorked(float hours) { this.worked += hours; }

    public void addHaul(Key item, int n) {
        if (n > 0) haul.merge(item, n, Integer::sum);
    }

    /** Larga parte da carga (fugindo de monstros). */
    public void dropHalf() {
        haul.replaceAll((k, v) -> v / 2);
        haul.values().removeIf(v -> v <= 0);
    }

    public void clearHaul() { haul.clear(); }

    void remove(UUID persona) {
        workers.remove(persona);
        escorts.remove(persona);
    }
}
