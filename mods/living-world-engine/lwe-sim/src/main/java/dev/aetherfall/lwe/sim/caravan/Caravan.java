package dev.aetherfall.lwe.sim.caravan;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Um grupo na estrada: caravana de comércio (carroceiro + escolta, com carga) ou patrulha que a vila manda atrás de
 * quem atacou uma caravana dela. Vai para o save.
 */
public final class Caravan {
    public enum Kind {
        /** Leva sobras para outra vila e traz o que falta em casa. */
        TRADE,
        /** Guardas que vão até o lugar de uma emboscada, enfrentam quem atacou e recolhem o que sobrou da carga. */
        PATROL,
        /** Emissário (com um guarda) levando uma proposta à capital de outro povo: paz ou aliança (item 4.2). */
        ENVOY,
        /** Refugiados de uma vila conquistada indo morar numa vila do próprio povo (item 4.6). */
        MIGRANTS;

        public static final Codec<Kind> CODEC = Codecs.enumCodec(Kind.class);
    }

    public enum Phase {
        /** Indo para o destino. */
        OUTBOUND,
        /** Voltando para casa. */
        RETURN;

        public static final Codec<Phase> CODEC = Codecs.enumCodec(Phase.class);
    }

    private record Road(Location pos, long moved, long since, int ambushes, String foe) {
        static final com.mojang.serialization.MapCodec<Road> MAP = RecordCodecBuilder.mapCodec(i -> i.group(
                Location.CODEC.fieldOf("pos").forGetter(Road::pos),
                Codec.LONG.fieldOf("moved").forGetter(Road::moved),
                Codec.LONG.fieldOf("since").forGetter(Road::since),
                Codec.INT.optionalFieldOf("ambushes", 0).forGetter(Road::ambushes),
                Codec.STRING.optionalFieldOf("foe", "").forGetter(Road::foe)
        ).apply(i, Road::new));
    }

    public static final Codec<Caravan> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Caravan::id),
            Kind.CODEC.optionalFieldOf("kind", Kind.TRADE).forGetter(Caravan::kind),
            Key.CODEC.optionalFieldOf("faction").forGetter(Caravan::faction),
            Codecs.UUID_CODEC.fieldOf("home").forGetter(Caravan::home),
            Codecs.UUID_CODEC.optionalFieldOf("dest").forGetter(Caravan::dest),
            Location.CODEC.fieldOf("goal").forGetter(Caravan::goal),
            Codecs.UUID_CODEC.listOf().fieldOf("members").forGetter(c -> List.copyOf(c.members)),
            Codecs.UUID_CODEC.optionalFieldOf("driver").forGetter(Caravan::driver),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("cargo", Map.of()).forGetter(c -> c.cargo),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("payment", Map.of()).forGetter(c -> c.payment),
            Phase.CODEC.optionalFieldOf("phase", Phase.OUTBOUND).forGetter(Caravan::phase),
            Road.MAP.forGetter(c -> new Road(c.position, c.moved, c.since, c.ambushes, c.foe))
    ).apply(i, (id, kind, faction, home, dest, goal, members, driver, cargo, payment, phase, road) -> {
        Caravan c = new Caravan(id, kind, faction, home, dest, goal, members, driver, cargo, road.pos(), road.since());
        c.payment.putAll(payment);
        c.phase = phase;
        c.moved = road.moved();
        c.ambushes = road.ambushes();
        c.foe = road.foe();
        return c;
    }));

    private final UUID id;
    private final Kind kind;
    private final Optional<Key> faction;
    private final UUID home;
    private final Optional<UUID> dest;
    private final Location goal;
    private final List<UUID> members;
    private Optional<UUID> driver;
    private final Map<Key, Integer> cargo = new LinkedHashMap<>();
    private final Map<Key, Integer> payment = new LinkedHashMap<>();
    private Phase phase = Phase.OUTBOUND;
    private Location position;
    private long moved;
    private final long since;
    private int ambushes;
    /** Quem a patrulha caça, quem atacou a caravana ("monstros", "bandidos" ou "faction:id"), ou a proposta do emissário. */
    private String foe = "";

    public Caravan(UUID id, Kind kind, Optional<Key> faction, UUID home, Optional<UUID> dest, Location goal, List<UUID> members,
                   Optional<UUID> driver, Map<Key, Integer> cargo, Location position, long since) {
        this.id = id;
        this.kind = kind;
        this.faction = faction;
        this.home = home;
        this.dest = dest;
        this.goal = goal;
        this.members = new ArrayList<>(members);
        this.driver = driver;
        this.cargo.putAll(cargo);
        this.position = position;
        this.moved = since;
        this.since = since;
    }

    public UUID id() { return id; }
    public Kind kind() { return kind; }
    public Optional<Key> faction() { return faction; }
    public UUID home() { return home; }
    public Optional<UUID> dest() { return dest; }
    /** Para onde vai na ida: o centro da vila de destino, ou o lugar da emboscada (patrulha). */
    public Location goal() { return goal; }
    public List<UUID> members() { return java.util.Collections.unmodifiableList(members); }
    /** O carroceiro (quem leva a carroça e negocia). Vazio se morreu: a escolta segue com a carga. */
    public Optional<UUID> driver() { return driver; }
    public Map<Key, Integer> cargo() { return java.util.Collections.unmodifiableMap(cargo); }
    public Map<Key, Integer> payment() { return java.util.Collections.unmodifiableMap(payment); }
    public Phase phase() { return phase; }
    public Location position() { return position; }
    public long moved() { return moved; }
    public long since() { return since; }
    public int ambushes() { return ambushes; }
    public String foe() { return foe; }

    public int cargoCount() {
        int n = 0;
        for (int v : cargo.values()) n += v;
        for (int v : payment.values()) n += v;
        return n;
    }

    void removeMember(UUID p) {
        members.remove(p);
        if (driver.filter(p::equals).isPresent()) driver = Optional.empty();
    }

    public void setPosition(Location p, long now) { this.position = p; this.moved = now; }
    public void setPhase(Phase p) { this.phase = p; }
    public void setFoe(String foe) { this.foe = foe; }
    public void ambushed() { ambushes++; }

    public void addCargo(Key item, int n) { if (n > 0) cargo.merge(item, n, Integer::sum); }
    public void addPayment(Key item, int n) { if (n > 0) payment.merge(item, n, Integer::sum); }
    /** Esvazia a carga que está indo e devolve o que havia. */
    public Map<Key, Integer> unloadCargo() {
        Map<Key, Integer> out = new LinkedHashMap<>(cargo);
        cargo.clear();
        return out;
    }
    public Map<Key, Integer> unloadPayment() {
        Map<Key, Integer> out = new LinkedHashMap<>(payment);
        payment.clear();
        return out;
    }
    /** Tira até {@code share} (0–1) de cada item da carga (ida e volta) e devolve o que saiu. */
    public Map<Key, Integer> lose(float share) {
        Map<Key, Integer> lost = new LinkedHashMap<>();
        for (Map<Key, Integer> m : List.of(cargo, payment)) {
            for (var e : new ArrayList<>(m.entrySet())) {
                int n = Math.round(e.getValue() * share);
                if (n <= 0) continue;
                lost.merge(e.getKey(), n, Integer::sum);
                if (n >= e.getValue()) m.remove(e.getKey());
                else m.put(e.getKey(), e.getValue() - n);
            }
        }
        return lost;
    }
}
