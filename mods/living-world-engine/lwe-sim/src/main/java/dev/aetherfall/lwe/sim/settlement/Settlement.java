package dev.aetherfall.lwe.sim.settlement;

import dev.aetherfall.lwe.sim.life.Inventory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Assentamento (versão mínima da Fase 2: identidade, centro, facção e moradores).
 * Prédios e evolução entram na Fase 4.
 */
public final class Settlement {
    /** Espaço do estoque de um assentamento sem depósitos construídos (uma pilha de caixotes). */
    public static final int DEFAULT_STOCKPILE_SLOTS = 27;

    public static final Codec<Settlement> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Settlement::id),
            Codec.STRING.fieldOf("name").forGetter(Settlement::name),
            Key.CODEC.optionalFieldOf("faction").forGetter(Settlement::faction),
            Location.CODEC.fieldOf("center").forGetter(Settlement::center),
            Codec.intRange(8, 2048).optionalFieldOf("radius", 64).forGetter(Settlement::radius),
            Codecs.UUID_CODEC.listOf().optionalFieldOf("residents", List.of()).forGetter(s -> List.copyOf(s.residents)),
            Codecs.UUID_CODEC.optionalFieldOf("leader").forGetter(Settlement::leader),
            Inventory.CODEC.optionalFieldOf("stockpile").forGetter(s -> Optional.of(s.stockpile))
    ).apply(i, (id, name, faction, center, radius, residents, leader, stock) -> new Settlement(id, name, faction,
            center, radius, residents, leader, stock.orElseGet(() -> new Inventory(DEFAULT_STOCKPILE_SLOTS)))));

    private final UUID id;
    private final String name;
    private Optional<Key> faction;
    private final Location center;
    private final int radius;
    private final Set<UUID> residents;
    private Optional<UUID> leader;
    private final Inventory stockpile;

    public Settlement(UUID id, String name, Optional<Key> faction, Location center, int radius,
                      List<UUID> residents, Optional<UUID> leader) {
        this(id, name, faction, center, radius, residents, leader, new Inventory(DEFAULT_STOCKPILE_SLOTS));
    }

    public Settlement(UUID id, String name, Optional<Key> faction, Location center, int radius,
                      List<UUID> residents, Optional<UUID> leader, Inventory stockpile) {
        this.id = id;
        this.name = name;
        this.faction = faction;
        this.center = center;
        this.radius = radius;
        this.residents = new LinkedHashSet<>(residents);
        this.leader = leader;
        this.stockpile = stockpile;
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public Optional<Key> faction() { return faction; }
    public Location center() { return center; }
    public int radius() { return radius; }
    public Set<UUID> residents() { return Collections.unmodifiableSet(residents); }
    public Optional<UUID> leader() { return leader; }
    /** Estoque da sociedade: o que é de todos no assentamento. */
    public Inventory stockpile() { return stockpile; }

    public void setFaction(Optional<Key> faction) { this.faction = faction; }
    public void setLeader(Optional<UUID> leader) { this.leader = leader; }

    boolean addResident(UUID persona) { return residents.add(persona); }
    boolean removeResident(UUID persona) {
        if (leader.filter(persona::equals).isPresent()) leader = Optional.empty();
        return residents.remove(persona);
    }

    public List<UUID> residentList() {
        return new ArrayList<>(residents);
    }
}
