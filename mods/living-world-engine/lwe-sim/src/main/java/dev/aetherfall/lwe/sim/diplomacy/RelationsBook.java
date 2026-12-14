package dev.aetherfall.lwe.sim.diplomacy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * O que a diplomacia lembra de cada par de povos (civilizações), além do estado que fica na {@code DiplomacyTable}:
 * tensão, queixas com motivo, cansaço de guerra, quando a última guerra acabou e até quando vale a trégua.
 * Vai para o save; saves antigos começam vazios.
 */
public final class RelationsBook {
    /** Uma queixa: {@code by} se sente ofendido por {@code against}. */
    public record Grievance(Key by, Key against, Motive motive, float weight, long tick) {
        static final Codec<Grievance> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("by").forGetter(Grievance::by),
                Key.CODEC.fieldOf("against").forGetter(Grievance::against),
                Motive.CODEC.fieldOf("motive").forGetter(Grievance::motive),
                Codec.FLOAT.fieldOf("weight").forGetter(Grievance::weight),
                Codec.LONG.fieldOf("tick").forGetter(Grievance::tick)
        ).apply(i, Grievance::new));
    }

    /** Estado de um par. {@code a} &lt; {@code b} na ordem das chaves. */
    public static final class Bond {
        static final Codec<Bond> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("a").forGetter(b -> b.a),
                Key.CODEC.fieldOf("b").forGetter(b -> b.b),
                Codec.FLOAT.optionalFieldOf("tension", 0f).forGetter(b -> b.tension),
                Grievance.CODEC.listOf().optionalFieldOf("grievances", List.of()).forGetter(b -> List.copyOf(b.grievances)),
                Codec.FLOAT.optionalFieldOf("weary_a", 0f).forGetter(b -> b.wearyA),
                Codec.FLOAT.optionalFieldOf("weary_b", 0f).forGetter(b -> b.wearyB),
                Motive.CODEC.optionalFieldOf("war_motive").forGetter(b -> b.warMotive),
                Key.CODEC.optionalFieldOf("war_by").forGetter(b -> b.warBy),
                Codec.LONG.optionalFieldOf("changed", 0L).forGetter(b -> b.changed),
                Codec.LONG.optionalFieldOf("last_war_end", Long.MIN_VALUE).forGetter(b -> b.lastWarEnd)
        ).apply(i, (a, b, tension, gr, wa, wb, motive, by, changed, end) -> {
            Bond x = new Bond(a, b);
            x.tension = tension;
            x.grievances.addAll(gr);
            x.wearyA = wa;
            x.wearyB = wb;
            x.warMotive = motive;
            x.warBy = by;
            x.changed = changed;
            x.lastWarEnd = end;
            return x;
        }));

        public final Key a, b;
        float tension;
        final List<Grievance> grievances = new ArrayList<>();
        float wearyA, wearyB;
        Optional<Motive> warMotive = Optional.empty();
        Optional<Key> warBy = Optional.empty();
        /** Quando o estado mudou pela última vez. */
        long changed;
        long lastWarEnd = Long.MIN_VALUE;

        Bond(Key a, Key b) {
            this.a = a;
            this.b = b;
        }

        public float tension() { return tension; }
        public List<Grievance> grievances() { return List.copyOf(grievances); }
        public float weariness(Key civ) { return civ.equals(a) ? wearyA : wearyB; }
        void tire(Key civ, float amount) {
            if (civ.equals(a)) wearyA = Math.min(100, Math.max(0, wearyA + amount));
            else wearyB = Math.min(100, Math.max(0, wearyB + amount));
        }
        /** Motivo da guerra atual (ou da última). */
        public Optional<Motive> warMotive() { return warMotive; }
        /** Quem declarou a guerra atual (ou a última). */
        public Optional<Key> warBy() { return warBy; }
        public long changed() { return changed; }
        public long lastWarEnd() { return lastWarEnd; }
        public Key other(Key civ) { return civ.equals(a) ? b : a; }

        /** A queixa mais pesada de {@code by} contra o outro. */
        public Optional<Grievance> strongest(Key by) {
            Grievance best = null;
            for (Grievance g : grievances) if (g.by().equals(by) && (best == null || g.weight() > best.weight())) best = g;
            return Optional.ofNullable(best);
        }

        /** Soma do peso das queixas de {@code by}. */
        public float grudge(Key by) {
            float s = 0;
            for (Grievance g : grievances) if (g.by().equals(by)) s += g.weight();
            return s;
        }
    }

    public static final Codec<RelationsBook> CODEC = Bond.CODEC.listOf().xmap(list -> {
        RelationsBook r = new RelationsBook();
        for (Bond b : list) r.bonds.put(key(b.a, b.b), b);
        return r;
    }, r -> List.copyOf(r.bonds.values()));

    private final Map<String, Bond> bonds = new TreeMap<>();

    private static String key(Key a, Key b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    public Bond bond(Key x, Key y) {
        if (x.equals(y)) throw new IllegalArgumentException("Um povo não tem relação consigo mesmo");
        return bonds.computeIfAbsent(key(x, y), k -> x.compareTo(y) <= 0 ? new Bond(x, y) : new Bond(y, x));
    }

    public Optional<Bond> find(Key x, Key y) {
        return Optional.ofNullable(bonds.get(key(x, y)));
    }

    public Collection<Bond> bonds() {
        return new ArrayList<>(bonds.values());
    }

    static Map<String, Bond> copy(RelationsBook r) { return new HashMap<>(r.bonds); }
}
