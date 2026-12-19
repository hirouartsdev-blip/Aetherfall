package dev.aetherfall.lwe.sim.justice;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Multas e visitas de cobrança. Vai para o save. */
public final class JusticeBook {
    /** Guardas a caminho da casa de um jogador (ou voltando dela). */
    public record Visit(UUID fine, UUID settlement, List<UUID> guards, Location target, long depart, long arrive,
                        long leave, Phase phase) {
        public enum Phase {
            GOING, AT_DOOR, RETURNING;

            public static final Codec<Phase> CODEC = Codecs.enumCodec(Phase.class);
        }

        static final Codec<Visit> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("fine").forGetter(Visit::fine),
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Visit::settlement),
                Codecs.UUID_CODEC.listOf().fieldOf("guards").forGetter(Visit::guards),
                Location.CODEC.fieldOf("target").forGetter(Visit::target),
                Codec.LONG.fieldOf("depart").forGetter(Visit::depart),
                Codec.LONG.fieldOf("arrive").forGetter(Visit::arrive),
                Codec.LONG.fieldOf("leave").forGetter(Visit::leave),
                Phase.CODEC.fieldOf("phase").forGetter(Visit::phase)
        ).apply(i, Visit::new));

        public Visit {
            guards = List.copyOf(guards);
        }

        public Visit with(Phase p, long leave) {
            return new Visit(fine, settlement, guards, target, depart, arrive, leave, p);
        }
    }

    public static final Codec<JusticeBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Fine.CODEC.listOf().optionalFieldOf("fines", List.of()).forGetter(b -> List.copyOf(b.fines.values())),
            Visit.CODEC.listOf().optionalFieldOf("visits", List.of()).forGetter(b -> List.copyOf(b.visits.values())),
            Codec.INT.optionalFieldOf("next", 1).forGetter(b -> b.next),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("settled", Map.of()).forGetter(b -> Map.copyOf(b.settled)),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("last_visit", Map.of()).forGetter(b -> Map.copyOf(b.lastVisit)),
            Codec.unboundedMap(Codecs.UUID_CODEC, Codecs.UUID_CODEC.listOf()).optionalFieldOf("citizens", Map.of())
                    .forGetter(b -> { Map<UUID, List<UUID>> m = new LinkedHashMap<>(); b.citizens.forEach((k, x) -> m.put(k, List.copyOf(x))); return m; })
    ).apply(i, (f, v, n, s, lv, cz) -> {
        JusticeBook b = new JusticeBook();
        for (Fine x : f) b.fines.put(x.id(), x);
        for (Visit x : v) b.visits.put(x.fine(), x);
        b.next = Math.max(n, f.stream().mapToInt(Fine::number).max().orElse(0) + 1);
        b.settled.putAll(s);
        b.lastVisit.putAll(lv);
        cz.forEach((k, x) -> b.citizens.put(k, new java.util.LinkedHashSet<>(x)));
        return b;
    }));

    private final Map<UUID, Fine> fines = new LinkedHashMap<>();
    private final Map<UUID, Visit> visits = new LinkedHashMap<>();
    /** Até quando ("vila|jogador") as contas estão acertadas: só o que veio depois conta para multa nova. */
    private final Map<String, Long> settled = new LinkedHashMap<>();
    private final Map<String, Long> lastVisit = new LinkedHashMap<>();
    private int next = 1;
    /** Jogadores que moram na vila (5.4). */
    private final Map<UUID, java.util.Set<UUID>> citizens = new LinkedHashMap<>();

    public boolean citizen(UUID settlement, UUID player) {
        return citizens.getOrDefault(settlement, java.util.Set.of()).contains(player);
    }

    public Optional<UUID> homeOf(UUID player) {
        for (Map.Entry<UUID, java.util.Set<UUID>> e : citizens.entrySet()) if (e.getValue().contains(player)) return Optional.of(e.getKey());
        return Optional.empty();
    }

    void addCitizen(UUID settlement, UUID player) {
        citizens.values().forEach(x -> x.remove(player));
        citizens.computeIfAbsent(settlement, k -> new java.util.LinkedHashSet<>()).add(player);
    }

    boolean removeCitizen(UUID settlement, UUID player) {
        java.util.Set<UUID> x = citizens.get(settlement);
        return x != null && x.remove(player);
    }

    static String key(UUID settlement, UUID player) {
        return settlement + "|" + player;
    }

    int nextNumber() { return next++; }

    void add(Fine f) { fines.put(f.id(), f); }

    void remove(UUID id) { fines.remove(id); }

    public Collection<Fine> fines() { return Collections.unmodifiableCollection(fines.values()); }

    public Optional<Fine> byNumber(int n) {
        for (Fine f : fines.values()) if (f.number() == n) return Optional.of(f);
        return Optional.empty();
    }

    public Optional<Fine> get(UUID id) { return Optional.ofNullable(fines.get(id)); }

    /** A multa em aberto deste jogador nesta vila. */
    public Optional<Fine> open(UUID settlement, UUID player) {
        for (Fine f : fines.values()) {
            if (f.settlement().equals(settlement) && f.player().equals(player) && f.state().open()) return Optional.of(f);
        }
        return Optional.empty();
    }

    public List<Fine> openOf(UUID player) {
        List<Fine> out = new ArrayList<>();
        for (Fine f : fines.values()) if (f.player().equals(player) && f.state().open()) out.add(f);
        return out;
    }

    public long settledUntil(UUID settlement, UUID player) {
        return settled.getOrDefault(key(settlement, player), Long.MIN_VALUE);
    }

    void settle(UUID settlement, UUID player, long tick) {
        settled.put(key(settlement, player), tick);
    }

    public Optional<Long> lastVisit(UUID settlement, UUID player) {
        return Optional.ofNullable(lastVisit.get(key(settlement, player)));
    }

    public Collection<Visit> visits() { return Collections.unmodifiableCollection(visits.values()); }

    public Optional<Visit> visit(UUID fine) { return Optional.ofNullable(visits.get(fine)); }

    void putVisit(Visit v) {
        visits.put(v.fine(), v);
    }

    void startVisit(Visit v, UUID player) {
        visits.put(v.fine(), v);
        lastVisit.put(key(v.settlement(), player), v.depart());
    }

    void endVisit(UUID fine) { visits.remove(fine); }

    public Optional<Visit> visitOf(UUID guard) {
        for (Visit v : visits.values()) if (v.guards().contains(guard)) return Optional.of(v);
        return Optional.empty();
    }
}
