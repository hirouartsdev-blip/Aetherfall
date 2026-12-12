package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Relações diplomáticas entre pares de civilizações (camada 5). Simétricas: A→B é igual a B→A.
 * Pares sem registro usam a postura padrão da civilização mais desconfiada.
 */
public final class DiplomacyTable {
    public record Relation(DiplomaticStatus status, float score, long since) {
        public static final Codec<Relation> CODEC = RecordCodecBuilder.create(i -> i.group(
                DiplomaticStatus.CODEC.fieldOf("status").forGetter(Relation::status),
                Codec.floatRange(-100f, 100f).optionalFieldOf("score", 0f).forGetter(Relation::score),
                Codec.LONG.optionalFieldOf("since", 0L).forGetter(Relation::since)
        ).apply(i, Relation::new));
    }

    private record Entry(Key a, Key b, Relation relation) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("a").forGetter(Entry::a),
                Key.CODEC.fieldOf("b").forGetter(Entry::b),
                Relation.CODEC.fieldOf("relation").forGetter(Entry::relation)
        ).apply(i, Entry::new));
    }

    public static final Codec<DiplomacyTable> CODEC = Entry.CODEC.listOf().xmap(DiplomacyTable::fromEntries, DiplomacyTable::entries);

    private final Map<String, Entry> relations = new TreeMap<>();

    private static DiplomacyTable fromEntries(List<Entry> list) {
        DiplomacyTable t = new DiplomacyTable();
        for (Entry e : list) t.relations.put(pairKey(e.a, e.b), e);
        return t;
    }

    private List<Entry> entries() {
        return new ArrayList<>(relations.values());
    }

    private static String pairKey(Key a, Key b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    public Relation get(Key a, Key b, Definitions defs) {
        if (a.equals(b)) return new Relation(DiplomaticStatus.ALLIED, 100, 0);
        Entry e = relations.get(pairKey(a, b));
        if (e != null) return e.relation;
        DiplomaticStatus sa = defs.civilization(a).map(CivilizationDef::strangerStance).orElse(DiplomaticStatus.NEUTRAL);
        DiplomaticStatus sb = defs.civilization(b).map(CivilizationDef::strangerStance).orElse(DiplomaticStatus.NEUTRAL);
        return new Relation(sa.ordinal() >= sb.ordinal() ? sa : sb, 0, 0);
    }

    public void set(Key a, Key b, DiplomaticStatus status, float score, long tick) {
        if (a.equals(b)) throw new IllegalArgumentException("Uma civilização não tem relação consigo mesma");
        relations.put(pairKey(a, b), new Entry(a.compareTo(b) <= 0 ? a : b, a.compareTo(b) <= 0 ? b : a,
                new Relation(status, Math.max(-100, Math.min(100, score)), tick)));
    }

    public int size() {
        return relations.size();
    }
}
