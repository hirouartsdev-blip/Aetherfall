package dev.aetherfall.lwe.sim.memory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A mente de uma Persona: lembranças mais um cache de opinião por sujeito.
 * O cache vale por um dia de jogo (o esquecimento é lento) e é invalidado quando uma
 * lembrança sobre aquele sujeito muda.
 */
public final class Mind {
    public static final Codec<Mind> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, 1024).optionalFieldOf("capacity", EpisodicMemory.DEFAULT_CAPACITY).forGetter(m -> m.memory.capacity()),
            EpisodicMemory.LIST_CODEC.optionalFieldOf("episodes", List.of()).forGetter(m -> m.memory.all())
    ).apply(i, (cap, eps) -> new Mind(new EpisodicMemory(cap, eps))));

    private final EpisodicMemory memory;
    private final Map<Subject, Cached> cache = new HashMap<>();

    public Mind(EpisodicMemory memory) {
        this.memory = memory;
    }

    public Mind() {
        this(new EpisodicMemory(EpisodicMemory.DEFAULT_CAPACITY));
    }

    public EpisodicMemory memory() {
        return memory;
    }

    public void remember(Episode e, Personality p, long now) {
        cache.remove(e.actor());
        Subject lost = memory.remember(e, p, now);
        if (lost != null) cache.remove(lost);
    }

    public Opinion opinionOf(Subject subject, Personality p, long now) {
        long day = SimTime.day(now);
        Cached c = cache.get(subject);
        if (c != null && c.day == day) return c.opinion;
        Opinion o = OpinionModel.compute(memory.about(subject), p, now);
        cache.put(subject, new Cached(day, o));
        return o;
    }

    /** Sujeitos sobre os quais há alguma lembrança. */
    public Set<Subject> knownSubjects() {
        Set<Subject> out = new LinkedHashSet<>();
        for (Episode e : memory.all()) out.add(e.actor());
        return out;
    }

    public void invalidate(Subject subject) {
        cache.remove(subject);
    }

    public void invalidateAll() {
        cache.clear();
    }

    private record Cached(long day, Opinion opinion) {}
}
