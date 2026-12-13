package dev.aetherfall.lwe.sim.persona;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.space.Location;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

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
 * Todas as Personas do servidor, com um índice por dimensão e chunk. O índice permite
 * responder "quem mora neste chunk que acabou de carregar?" sem percorrer todo mundo.
 */
public final class PersonaRegistry {
    private final Map<UUID, Persona> byId = new LinkedHashMap<>();
    private final Map<Key, Long2ObjectOpenHashMap<Set<UUID>>> byChunk = new HashMap<>();
    private int limit;

    public PersonaRegistry(int limit) {
        this.limit = limit;
    }

    public int limit() {
        return limit;
    }

    public void setLimit(int limit) {
        this.limit = limit;
    }

    public int size() {
        return byId.size();
    }

    public int aliveCount() {
        int n = 0;
        for (Persona p : byId.values()) if (p.alive()) n++;
        return n;
    }

    /** Adiciona uma Persona. Recusa (retorna false) se o limite de Personas vivas foi atingido. */
    public boolean add(Persona p) {
        if (byId.containsKey(p.id())) throw new IllegalArgumentException("Persona repetida: " + p.id());
        if (p.alive() && aliveCount() >= limit) return false;
        byId.put(p.id(), p);
        index(p);
        return true;
    }

    /** Carrega do save sem aplicar o limite (o limite só impede criar novas). */
    public void restore(Persona p) {
        byId.put(p.id(), p);
        index(p);
    }

    public Optional<Persona> get(UUID id) {
        return Optional.ofNullable(byId.get(id));
    }

    public Collection<Persona> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    public void move(Persona p, Location to) {
        unindex(p);
        p.setLocation(to);
        index(p);
    }

    public void kill(Persona p) {
        p.markDead();
        unindex(p);
    }

    public boolean remove(UUID id) {
        Persona p = byId.remove(id);
        if (p == null) return false;
        unindex(p);
        return true;
    }

    /** Personas vivas cuja última posição conhecida está no chunk. */
    public List<Persona> inChunk(Key dimension, int cx, int cz) {
        Long2ObjectOpenHashMap<Set<UUID>> dim = byChunk.get(dimension);
        if (dim == null) return List.of();
        Set<UUID> ids = dim.get(Location.chunkKey(cx, cz));
        if (ids == null) return List.of();
        List<Persona> out = new ArrayList<>(ids.size());
        for (UUID id : ids) out.add(byId.get(id));
        return out;
    }

    /** Personas vivas num raio horizontal (varre só os chunks do raio). */
    public List<Persona> near(Location center, double radius) {
        List<Persona> out = new ArrayList<>();
        int r = (int) Math.ceil(radius / 16.0);
        int cx = center.chunkX(), cz = center.chunkZ();
        double r2 = radius * radius;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (Persona p : inChunk(center.dimension(), cx + dx, cz + dz)) {
                    double ddx = p.location().x() - center.x(), ddz = p.location().z() - center.z();
                    if (ddx * ddx + ddz * ddz <= r2) out.add(p);
                }
            }
        }
        return out;
    }

    private void index(Persona p) {
        if (!p.alive()) return;
        byChunk.computeIfAbsent(p.location().dimension(), k -> new Long2ObjectOpenHashMap<>())
                .computeIfAbsent(p.location().chunkKey(), k -> new LinkedHashSet<>())
                .add(p.id());
    }

    private void unindex(Persona p) {
        Long2ObjectOpenHashMap<Set<UUID>> dim = byChunk.get(p.location().dimension());
        if (dim == null) return;
        long key = p.location().chunkKey();
        Set<UUID> ids = dim.get(key);
        if (ids == null) return;
        ids.remove(p.id());
        if (ids.isEmpty()) dim.remove(key);
    }
}
