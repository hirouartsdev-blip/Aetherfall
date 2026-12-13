package dev.aetherfall.lwe.sim.life;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Agenda diária: a partir de cada hora (0 a 23, relógio do mundo), qual atividade vale.
 * A última entrada continua valendo depois da meia-noite até a primeira entrada.
 */
public record Schedule(List<Entry> entries) {
    public record Entry(int from, Activity activity) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 23).fieldOf("from").forGetter(Entry::from),
                Activity.CODEC.fieldOf("activity").forGetter(Entry::activity)
        ).apply(i, Entry::new));
    }

    public static final Codec<Schedule> CODEC = Entry.CODEC.listOf()
            .comapFlatMap(Schedule::validate, Schedule::entries);

    /** Agenda usada por quem não tem profissão ou cuja profissão não define agenda. */
    public static final Schedule DEFAULT = new Schedule(List.of(
            new Entry(6, Activity.EAT),
            new Entry(7, Activity.WORK),
            new Entry(12, Activity.EAT),
            new Entry(13, Activity.WORK),
            new Entry(18, Activity.EAT),
            new Entry(19, Activity.LEISURE),
            new Entry(22, Activity.SLEEP)));

    public Schedule {
        List<Entry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt(Entry::from));
        entries = List.copyOf(sorted);
    }

    private static DataResult<Schedule> validate(List<Entry> entries) {
        if (entries.isEmpty()) return DataResult.error(() -> "A agenda precisa de pelo menos uma entrada");
        long distinct = entries.stream().mapToInt(Entry::from).distinct().count();
        if (distinct != entries.size()) return DataResult.error(() -> "A agenda tem duas entradas na mesma hora");
        return DataResult.success(new Schedule(entries));
    }

    /** Atividade na hora dada (0 a 23). */
    public Activity at(int hour) {
        int h = Math.floorMod(hour, 24);
        Activity current = entries.get(entries.size() - 1).activity();
        for (Entry e : entries) {
            if (e.from() <= h) current = e.activity();
            else break;
        }
        return current;
    }
}
