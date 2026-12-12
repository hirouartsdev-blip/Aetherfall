package dev.aetherfall.lwe.sim.memory;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * Memória episódica limitada. Quando enche, esquece a lembrança menos importante; repetições
 * do mesmo acontecimento no mesmo dia reforçam a lembrança existente em vez de ocupar espaço.
 */
public final class EpisodicMemory {
    public static final int DEFAULT_CAPACITY = 32;
    public static final Codec<List<Episode>> LIST_CODEC = Episode.CODEC.listOf();

    private final List<Episode> episodes;
    private int capacity;

    public EpisodicMemory(int capacity) {
        this(capacity, List.of());
    }

    public EpisodicMemory(int capacity, List<Episode> initial) {
        if (capacity < 1) throw new IllegalArgumentException("Capacidade deve ser ≥ 1");
        this.capacity = capacity;
        this.episodes = new ArrayList<>(initial);
    }

    public List<Episode> all() {
        return Collections.unmodifiableList(episodes);
    }

    public List<Episode> about(Subject subject) {
        List<Episode> out = new ArrayList<>();
        for (Episode e : episodes) if (e.actor().equals(subject)) out.add(e);
        return out;
    }

    public int size() {
        return episodes.size();
    }

    public int capacity() {
        return capacity;
    }

    /**
     * Guarda uma lembrança. Retorna o sujeito da lembrança esquecida, se alguma precisou sair
     * (para quem mantém cache de opinião saber o que invalidar), ou {@code null}.
     */
    public Subject remember(Episode e, Personality p, long now) {
        for (int i = 0; i < episodes.size(); i++) {
            Episode old = episodes.get(i);
            if (old.deed() == e.deed() && old.actor().equals(e.actor())
                    && Math.abs(old.tick() - e.tick()) < SimTime.TICKS_PER_DAY) {
                episodes.set(i, old.reinforcedBy(e));
                return null;
            }
        }
        episodes.add(e);
        return episodes.size() > capacity ? evictOne(p, now) : null;
    }

    /** Muda a capacidade (configuração do servidor), esquecendo o excedente. */
    public List<Subject> resize(int newCapacity, Personality p, long now) {
        if (newCapacity < 1) throw new IllegalArgumentException("Capacidade deve ser ≥ 1");
        capacity = newCapacity;
        List<Subject> lost = new ArrayList<>();
        while (episodes.size() > capacity) lost.add(evictOne(p, now));
        return lost;
    }

    /** Substitui as lembranças que satisfazem o filtro (usado pelo perdão). */
    public void replaceAll(Predicate<Episode> filter, java.util.function.UnaryOperator<Episode> op) {
        for (int i = 0; i < episodes.size(); i++) {
            if (filter.test(episodes.get(i))) episodes.set(i, op.apply(episodes.get(i)));
        }
    }

    public boolean forgetAbout(Subject subject) {
        return episodes.removeIf(e -> e.actor().equals(subject));
    }

    private Subject evictOne(Personality p, long now) {
        int worst = -1;
        double worstSalience = Double.MAX_VALUE;
        for (int i = 0; i < episodes.size(); i++) {
            double s = OpinionModel.salience(episodes.get(i), p, now);
            if (s < worstSalience) {
                worstSalience = s;
                worst = i;
            }
        }
        return episodes.remove(worst).actor();
    }
}
