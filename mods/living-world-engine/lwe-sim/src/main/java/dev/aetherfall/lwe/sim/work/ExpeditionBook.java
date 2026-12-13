package dev.aetherfall.lwe.sim.work;

import com.mojang.serialization.Codec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Grupos de mineração fora de casa. Vai para o save. */
public final class ExpeditionBook {
    public static final Codec<ExpeditionBook> CODEC = Expedition.CODEC.listOf().xmap(list -> {
        ExpeditionBook b = new ExpeditionBook();
        list.forEach(b::add);
        return b;
    }, b -> List.copyOf(b.all.values()));

    private final Map<UUID, Expedition> all = new LinkedHashMap<>();
    private final Map<UUID, UUID> ofMember = new HashMap<>();

    public void add(Expedition e) {
        all.put(e.id(), e);
        for (UUID m : e.members()) ofMember.put(m, e.id());
    }

    public void remove(Expedition e) {
        all.remove(e.id());
        for (UUID m : e.members()) ofMember.remove(m, e.id());
    }

    public void dropMember(Expedition e, UUID persona) {
        e.remove(persona);
        ofMember.remove(persona, e.id());
    }

    public Collection<Expedition> all() {
        return new ArrayList<>(all.values());
    }

    public int size() {
        return all.size();
    }

    public Optional<Expedition> get(UUID id) {
        return Optional.ofNullable(all.get(id));
    }

    public Optional<Expedition> of(UUID persona) {
        UUID e = ofMember.get(persona);
        return e == null ? Optional.empty() : Optional.ofNullable(all.get(e));
    }

    public Optional<Expedition> from(UUID home) {
        return all.values().stream().filter(e -> e.home().equals(home)).findFirst();
    }
}
