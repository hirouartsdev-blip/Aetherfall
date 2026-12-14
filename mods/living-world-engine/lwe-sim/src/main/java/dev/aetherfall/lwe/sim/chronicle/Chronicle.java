package dev.aetherfall.lwe.sim.chronicle;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A crônica do mundo: o que aconteceu, e quais povoados já ficaram sabendo (e quando).
 *
 * <p>Notícia não é instantânea: cada povoado só "conhece" uma notícia depois que algum viajante
 * pôde trazê-la (ver {@code ChronicleService}). Quem conversa com um NPC ouve só o que o povoado
 * dele já sabe.
 *
 * <p>Tudo aqui vai para o save, com limites para não crescer sem fim.
 */
public final class Chronicle {
    /** Máximo de notícias guardadas; as mais antigas e menos importantes saem primeiro. */
    public static final int MAX_ENTRIES = 4000;
    /** Máximo de notícias que cada povoado lembra. */
    public static final int MAX_KNOWN_PER_SETTLEMENT = 300;
    /** Quantas notícias já contadas a cada jogador são lembradas (para não repetir). */
    public static final int MAX_TOLD_PER_PLAYER = 96;

    /** Quando um povoado ficou sabendo de uma notícia. */
    public record Learned(long entry, long tick) {
        static final Codec<Learned> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("e").forGetter(Learned::entry),
                Codec.LONG.fieldOf("t").forGetter(Learned::tick)
        ).apply(i, Learned::new));
    }

    /** O que o observador viu de cada povoado na última passada (para perceber mudanças). */
    public static final class Seen {
        static final Codec<Seen> CODEC = RecordCodecBuilder.create(i -> i.group(
                SettlementTier.CODEC.optionalFieldOf("tier", SettlementTier.CAMP).forGetter(s -> s.tier),
                Codec.BOOL.optionalFieldOf("abandoned", false).forGetter(s -> s.abandoned),
                Codecs.UUID_CODEC.optionalFieldOf("leader").forGetter(s -> s.leader),
                Codecs.UUID_CODEC.listOf().optionalFieldOf("built", List.of()).forGetter(s -> List.copyOf(s.built)),
                Key.CODEC.optionalFieldOf("faction").forGetter(s -> s.faction)
        ).apply(i, (t, a, l, b, f) -> {
            Seen s = new Seen();
            s.tier = t;
            s.abandoned = a;
            s.leader = l;
            s.built.addAll(b);
            s.faction = f;
            return s;
        }));

        public SettlementTier tier = SettlementTier.CAMP;
        public boolean abandoned;
        public Optional<UUID> leader = Optional.empty();
        public final Set<UUID> built = new LinkedHashSet<>();
        public Optional<Key> faction = Optional.empty();
    }

    public static final Codec<Chronicle> CODEC = RecordCodecBuilder.create(i -> i.group(
            ChronicleEntry.CODEC.listOf().optionalFieldOf("entries", List.of()).forGetter(c -> List.copyOf(c.entries.values())),
            Codec.LONG.optionalFieldOf("next", 1L).forGetter(c -> c.nextId),
            Codec.unboundedMap(Codecs.UUID_CODEC, Learned.CODEC.listOf()).optionalFieldOf("known", Map.of())
                    .forGetter(c -> c.encodeKnown()),
            Codec.unboundedMap(Codecs.UUID_CODEC, Codec.LONG.listOf()).optionalFieldOf("told", Map.of())
                    .forGetter(c -> c.encodeTold()),
            Codec.unboundedMap(Codecs.UUID_CODEC, Seen.CODEC).optionalFieldOf("seen", Map.of())
                    .forGetter(c -> Map.copyOf(c.seen)),
            Codec.STRING.listOf().optionalFieldOf("routes", List.of()).forGetter(c -> List.copyOf(c.routes)),
            Codec.BOOL.optionalFieldOf("initialized", false).forGetter(c -> c.initialized)
    ).apply(i, Chronicle::new));

    private final LinkedHashMap<Long, ChronicleEntry> entries = new LinkedHashMap<>();
    private long nextId = 1;
    private final Map<UUID, LinkedHashMap<Long, Long>> known = new HashMap<>();
    private final Map<UUID, ArrayDeque<Long>> told = new HashMap<>();
    private final Map<UUID, Seen> seen = new HashMap<>();
    private final Set<String> routes = new LinkedHashSet<>();
    private boolean initialized;

    public Chronicle() {}

    private Chronicle(List<ChronicleEntry> e, long next, Map<UUID, List<Learned>> k, Map<UUID, List<Long>> t,
                      Map<UUID, Seen> s, List<String> r, boolean init) {
        for (ChronicleEntry x : e) entries.put(x.id(), x);
        nextId = Math.max(next, entries.keySet().stream().mapToLong(Long::longValue).max().orElse(0) + 1);
        k.forEach((settlement, list) -> {
            LinkedHashMap<Long, Long> m = new LinkedHashMap<>();
            for (Learned l : list) if (entries.containsKey(l.entry())) m.put(l.entry(), l.tick());
            known.put(settlement, m);
        });
        t.forEach((player, list) -> told.put(player, new ArrayDeque<>(list)));
        seen.putAll(s);
        routes.addAll(r);
        initialized = init;
    }

    private Map<UUID, List<Learned>> encodeKnown() {
        Map<UUID, List<Learned>> out = new LinkedHashMap<>();
        known.forEach((s, m) -> {
            List<Learned> list = new ArrayList<>(m.size());
            m.forEach((e, t) -> list.add(new Learned(e, t)));
            out.put(s, list);
        });
        return out;
    }

    private Map<UUID, List<Long>> encodeTold() {
        Map<UUID, List<Long>> out = new LinkedHashMap<>();
        told.forEach((p, d) -> out.put(p, List.copyOf(d)));
        return out;
    }

    // ------------------------------------------------------------------ registro

    /**
     * Registra um acontecimento. O próprio povoado (se houver) fica sabendo na hora; os demais só
     * quando a notícia chegar até eles.
     */
    public ChronicleEntry add(long tick, NewsKind kind, Optional<UUID> settlement, Optional<Key> faction,
                              Optional<Location> where, String text, int importance) {
        ChronicleEntry e = new ChronicleEntry(nextId++, tick, kind, settlement, faction, where, text, importance);
        entries.put(e.id(), e);
        settlement.ifPresent(s -> learn(s, e.id(), tick));
        trim();
        return e;
    }

    private void trim() {
        if (entries.size() <= MAX_ENTRIES) return;
        // Sai primeiro a notícia de importância 1 mais antiga; se não houver, a mais antiga de todas.
        Long victim = null;
        for (ChronicleEntry e : entries.values()) {
            if (e.importance() == 1) {
                victim = e.id();
                break;
            }
        }
        if (victim == null) victim = entries.keySet().iterator().next();
        forgetEntry(victim);
    }

    private void forgetEntry(long id) {
        entries.remove(id);
        for (LinkedHashMap<Long, Long> m : known.values()) m.remove(id);
    }

    public Optional<ChronicleEntry> entry(long id) {
        return Optional.ofNullable(entries.get(id));
    }

    /** Todas as notícias, da mais antiga para a mais nova. */
    public Collection<ChronicleEntry> entries() {
        return Collections.unmodifiableCollection(entries.values());
    }

    public int size() {
        return entries.size();
    }

    /** Acontecimentos de um povoado (a história dele), do mais antigo para o mais novo. */
    public List<ChronicleEntry> about(UUID settlement) {
        List<ChronicleEntry> out = new ArrayList<>();
        for (ChronicleEntry e : entries.values()) if (e.settlement().filter(settlement::equals).isPresent()) out.add(e);
        return out;
    }

    // ------------------------------------------------------------------ quem sabe o quê

    /** O povoado fica sabendo da notícia no tick dado. Retorna true se era novidade. */
    public boolean learn(UUID settlement, long entry, long tick) {
        if (!entries.containsKey(entry)) return false;
        LinkedHashMap<Long, Long> m = known.computeIfAbsent(settlement, x -> new LinkedHashMap<>());
        if (m.containsKey(entry)) return false;
        m.put(entry, tick);
        while (m.size() > MAX_KNOWN_PER_SETTLEMENT) m.remove(m.keySet().iterator().next());
        return true;
    }

    public boolean knows(UUID settlement, long entry) {
        LinkedHashMap<Long, Long> m = known.get(settlement);
        return m != null && m.containsKey(entry);
    }

    /** Quando o povoado ficou sabendo; vazio se não sabe. */
    public Optional<Long> learnedAt(UUID settlement, long entry) {
        LinkedHashMap<Long, Long> m = known.get(settlement);
        return m == null ? Optional.empty() : Optional.ofNullable(m.get(entry));
    }

    /** Notícias que o povoado conhece (id → quando soube). */
    public Map<Long, Long> knownBy(UUID settlement) {
        return Collections.unmodifiableMap(known.getOrDefault(settlement, new LinkedHashMap<>()));
    }

    /** Povoados que conhecem alguma notícia. */
    public Set<UUID> knowers() {
        return Collections.unmodifiableSet(known.keySet());
    }

    /** O povoado sumiu de vez: esquece o que sabia. */
    public void forgetSettlement(UUID settlement) {
        known.remove(settlement);
        seen.remove(settlement);
    }

    // ------------------------------------------------------------------ jogadores

    public boolean toldTo(UUID player, long entry) {
        ArrayDeque<Long> d = told.get(player);
        return d != null && d.contains(entry);
    }

    public void markTold(UUID player, long entry) {
        ArrayDeque<Long> d = told.computeIfAbsent(player, x -> new ArrayDeque<>());
        if (d.contains(entry)) return;
        d.addLast(entry);
        while (d.size() > MAX_TOLD_PER_PLAYER) d.removeFirst();
    }

    // ------------------------------------------------------------------ observador

    public Map<UUID, Seen> seen() {
        return seen;
    }

    /** Registra uma rota de comércio entre dois povoados; true se é a primeira vez. */
    public boolean newRoute(UUID a, UUID b) {
        String key = a.compareTo(b) < 0 ? a + ">" + b : b + ">" + a;
        if (routes.contains(key)) return false;
        routes.add(key);
        if (routes.size() > 2000) routes.remove(routes.iterator().next());
        return true;
    }

    public boolean initialized() {
        return initialized;
    }

    public void setInitialized(boolean v) {
        initialized = v;
    }
}
