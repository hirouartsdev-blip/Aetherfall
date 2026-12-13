package dev.aetherfall.lwe.sim.rumor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Quem sabe o quê. Um boato só existe enquanto alguém vivo o conhece ou o carrega:
 * se todas as testemunhas morrerem, ninguém fica sabendo.
 */
public final class RumorBook {
    public static final Codec<RumorBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Rumor.CODEC.listOf().optionalFieldOf("rumors", List.of()).forGetter(b -> List.copyOf(b.rumors.values())),
            Codec.unboundedMap(Codecs.UUID_CODEC, RumorKnowledge.CODEC.listOf()).optionalFieldOf("knowledge", Map.of())
                    .forGetter(b -> Map.copyOf(b.knowledge)),
            Courier.CODEC.listOf().optionalFieldOf("couriers", List.of()).forGetter(b -> List.copyOf(b.couriers.values()))
    ).apply(i, RumorBook::new));

    private final Map<UUID, Rumor> rumors = new LinkedHashMap<>();
    private final Map<UUID, List<RumorKnowledge>> knowledge = new LinkedHashMap<>();
    private final Map<UUID, Courier> couriers = new LinkedHashMap<>();

    public RumorBook() {}

    private RumorBook(List<Rumor> r, Map<UUID, List<RumorKnowledge>> k, List<Courier> c) {
        for (Rumor x : r) rumors.put(x.id(), x);
        k.forEach((p, list) -> knowledge.put(p, new ArrayList<>(list)));
        for (Courier x : c) couriers.put(x.id(), x);
    }

    public void record(Rumor rumor) {
        rumors.putIfAbsent(rumor.id(), rumor);
    }

    public Optional<Rumor> rumor(UUID id) {
        return Optional.ofNullable(rumors.get(id));
    }

    public int rumorCount() {
        return rumors.size();
    }

    public List<RumorKnowledge> knownBy(UUID persona) {
        return Collections.unmodifiableList(knowledge.getOrDefault(persona, List.of()));
    }

    public Optional<RumorKnowledge> knowledge(UUID persona, UUID rumor) {
        for (RumorKnowledge k : knowledge.getOrDefault(persona, List.of())) {
            if (k.rumor().equals(rumor)) return Optional.of(k);
        }
        return Optional.empty();
    }

    public boolean knows(UUID persona, UUID rumor) {
        return knowledge(persona, rumor).isPresent();
    }

    /**
     * Ensina um boato. Só aceita se for novo ou mais fiel que a versão atual. Se passar do
     * limite, esquece a versão menos fiel. Retorna true se aprendeu algo.
     */
    public boolean learn(UUID persona, RumorKnowledge k, int capacity) {
        if (!rumors.containsKey(k.rumor())) throw new IllegalArgumentException("Boato desconhecido: " + k.rumor());
        List<RumorKnowledge> list = knowledge.computeIfAbsent(persona, x -> new ArrayList<>());
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).rumor().equals(k.rumor())) {
                if (list.get(i).fidelity() >= k.fidelity()) return false;
                list.set(i, k);
                return true;
            }
        }
        list.add(k);
        while (list.size() > capacity) {
            int worst = 0;
            for (int i = 1; i < list.size(); i++) {
                RumorKnowledge a = list.get(i), b = list.get(worst);
                if (a.fidelity() < b.fidelity() || a.fidelity() == b.fidelity() && a.learned() < b.learned()) worst = i;
            }
            if (list.get(worst).rumor().equals(k.rumor())) {
                list.remove(worst);
                return false;
            }
            list.remove(worst);
        }
        return true;
    }

    public void forgetPersona(UUID persona) {
        knowledge.remove(persona);
    }

    public void dispatch(Courier c) {
        couriers.put(c.id(), c);
    }

    public Collection<Courier> couriers() {
        return Collections.unmodifiableCollection(couriers.values());
    }

    public Optional<Courier> removeCourier(UUID id) {
        return Optional.ofNullable(couriers.remove(id));
    }

    /** Couriers que chegam até {@code now}, retirados da lista. */
    public List<Courier> takeArrivals(long now) {
        List<Courier> out = new ArrayList<>();
        couriers.values().removeIf(c -> {
            if (c.arrive() <= now) {
                out.add(c);
                return true;
            }
            return false;
        });
        out.sort(java.util.Comparator.comparingLong(Courier::arrive));
        return out;
    }

    /** Apaga boatos que ninguém conhece nem carrega. Retorna quantos foram apagados. */
    public int collectGarbage() {
        Set<UUID> alive = new HashSet<>();
        for (List<RumorKnowledge> list : knowledge.values()) for (RumorKnowledge k : list) alive.add(k.rumor());
        for (Courier c : couriers.values()) for (RumorKnowledge k : c.cargo()) alive.add(k.rumor());
        int before = rumors.size();
        rumors.keySet().retainAll(alive);
        knowledge.values().removeIf(List::isEmpty);
        return before - rumors.size();
    }
}
