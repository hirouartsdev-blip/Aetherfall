package dev.aetherfall.lwe.sim.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Assentamentos e grupos, com índice reverso "Persona → grupos". */
public final class Communities {
    public static final Codec<Communities> CODEC = RecordCodecBuilder.create(i -> i.group(
            Settlement.CODEC.listOf().optionalFieldOf("settlements", List.of()).forGetter(c -> List.copyOf(c.settlements.values())),
            Group.CODEC.listOf().optionalFieldOf("groups", List.of()).forGetter(c -> List.copyOf(c.groups.values())),
            // Estradas entre vilas (campo novo e opcional: saves antigos começam sem nenhuma).
            Highway.CODEC.listOf().optionalFieldOf("highways", List.of()).forGetter(c -> List.copyOf(c.highways)),
            // Muralhas das vilas (campo novo e opcional).
            WallWork.CODEC.listOf().optionalFieldOf("walls", List.of()).forGetter(c -> List.copyOf(c.walls.values()))
    ).apply(i, Communities::new));

    private final Map<UUID, Settlement> settlements = new LinkedHashMap<>();
    private final Map<UUID, Group> groups = new LinkedHashMap<>();
    private final Map<UUID, List<UUID>> groupsOfPersona = new HashMap<>();
    private final List<Highway> highways = new ArrayList<>();
    private final Map<UUID, WallWork> walls = new LinkedHashMap<>();
    private long epoch;

    public Communities() {}

    private Communities(List<Settlement> s, List<Group> g, List<Highway> h, List<WallWork> w) {
        highways.addAll(h);
        for (WallWork x : w) walls.put(x.settlement(), x);
        for (Settlement x : s) settlements.put(x.id(), x);
        for (Group x : g) {
            groups.put(x.id(), x);
            for (UUID m : x.members()) groupsOfPersona.computeIfAbsent(m, k -> new ArrayList<>()).add(x.id());
        }
    }

    /** Aumenta sempre que a composição de algum grupo ou assentamento muda (invalida caches). */
    public long epoch() {
        return epoch;
    }

    public void addSettlement(Settlement s) {
        settlements.put(s.id(), s);
        epoch++;
    }

    /** Remove o assentamento (abandonado ou destruído). Os moradores ficam sem casa. */
    public Optional<Settlement> removeSettlement(UUID id) {
        Settlement s = settlements.remove(id);
        if (s != null) epoch++;
        return Optional.ofNullable(s);
    }

    public void addGroup(Group g) {
        groups.put(g.id(), g);
        for (UUID m : g.members()) groupsOfPersona.computeIfAbsent(m, k -> new ArrayList<>()).add(g.id());
        epoch++;
    }

    /** A muralha da vila, se ela já começou uma. */
    public Optional<WallWork> wall(UUID settlement) {
        return Optional.ofNullable(walls.get(settlement));
    }

    public void removeWall(UUID settlement) {
        walls.remove(settlement);
    }

    public void putWall(WallWork w) {
        walls.put(w.settlement(), w);
    }

    public Collection<WallWork> walls() {
        return Collections.unmodifiableCollection(walls.values());
    }

    /** Estradas entre vilas (prontas e em obra). */
    public List<Highway> highways() {
        return highways;
    }

    public Optional<Highway> highway(UUID a, UUID b) {
        for (Highway h : highways) if (h.links(a, b)) return Optional.of(h);
        return Optional.empty();
    }

    public Optional<Settlement> settlement(UUID id) {
        return Optional.ofNullable(settlements.get(id));
    }

    public Optional<Group> group(UUID id) {
        return Optional.ofNullable(groups.get(id));
    }

    public Collection<Settlement> settlements() {
        return Collections.unmodifiableCollection(settlements.values());
    }

    public Collection<Group> groups() {
        return Collections.unmodifiableCollection(groups.values());
    }

    public List<Group> groupsOf(UUID persona) {
        List<UUID> ids = groupsOfPersona.getOrDefault(persona, List.of());
        List<Group> out = new ArrayList<>(ids.size());
        for (UUID id : ids) out.add(groups.get(id));
        return out;
    }

    public boolean moveIn(Settlement s, UUID persona) {
        boolean changed = s.addResident(persona);
        if (changed) epoch++;
        return changed;
    }

    public boolean moveOut(Settlement s, UUID persona) {
        boolean changed = s.removeResident(persona);
        if (changed) epoch++;
        return changed;
    }

    public boolean join(Group g, UUID persona) {
        boolean changed = g.add(persona);
        if (changed) {
            groupsOfPersona.computeIfAbsent(persona, k -> new ArrayList<>()).add(g.id());
            epoch++;
        }
        return changed;
    }

    public boolean leave(Group g, UUID persona) {
        boolean changed = g.remove(persona);
        if (changed) {
            List<UUID> ids = groupsOfPersona.get(persona);
            if (ids != null) ids.remove(g.id());
            epoch++;
        }
        return changed;
    }

    /** Remove a Persona de todos os grupos e assentamentos (morte). */
    public void forget(UUID persona) {
        for (Group g : groupsOf(persona)) g.remove(persona);
        groupsOfPersona.remove(persona);
        for (Settlement s : settlements.values()) s.removeResident(persona);
        epoch++;
    }
}
