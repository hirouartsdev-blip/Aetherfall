package dev.aetherfall.lwe.sim.persona;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Inventory;
import dev.aetherfall.lwe.sim.life.Needs;
import dev.aetherfall.lwe.sim.memory.Mind;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.Optional;
import java.util.UUID;

/**
 * O registro permanente de um NPC. Sempre existe, com ou sem jogadores por perto.
 * A entidade no mundo é só o "corpo" temporário desta Persona.
 */
public final class Persona {
    /** Usado para saves anteriores ao inventário (o limite real vem da espécie). */
    public static final int DEFAULT_CARRY_SLOTS = 9;

    public static final Codec<Persona> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Persona::id),
            Codec.STRING.fieldOf("name").forGetter(Persona::name),
            Key.CODEC.fieldOf("species").forGetter(Persona::species),
            Key.CODEC.optionalFieldOf("faction").forGetter(Persona::faction),
            Key.CODEC.optionalFieldOf("profession").forGetter(Persona::profession),
            Codecs.UUID_CODEC.optionalFieldOf("home").forGetter(Persona::home),
            Personality.CODEC.fieldOf("personality").forGetter(Persona::personality),
            Mind.CODEC.fieldOf("mind").forGetter(Persona::mind),
            Location.CODEC.fieldOf("location").forGetter(Persona::location),
            Codec.LONG.fieldOf("born").forGetter(Persona::bornTick),
            Codec.floatRange(0f, 1f).optionalFieldOf("health", 1f).forGetter(Persona::health),
            Codec.BOOL.optionalFieldOf("alive", true).forGetter(Persona::alive),
            Inventory.CODEC.optionalFieldOf("inventory").forGetter(p -> Optional.of(p.inventory)),
            Needs.CODEC.optionalFieldOf("needs").forGetter(p -> Optional.of(p.needs)),
            Codec.INT.optionalFieldOf("veterancy", 0).forGetter(Persona::veterancy),
            dev.aetherfall.lwe.sim.magic.Grimoire.CODEC.optionalFieldOf("grimoire")
                    .forGetter(p -> p.grimoire.empty() ? Optional.empty() : Optional.of(p.grimoire))
    ).apply(i, (id, name, species, faction, profession, home, personality, mind, location, born, health, alive, inv, needs, vet, gr) -> {
        Persona p = new Persona(id, name, species, faction, profession, home, personality, mind, location, born, health, alive,
                inv.orElseGet(() -> new Inventory(DEFAULT_CARRY_SLOTS)), needs.orElseGet(Needs::fresh));
        p.veterancy = vet;
        gr.ifPresent(g -> p.grimoire = g);
        return p;
    }));

    private final UUID id;
    private String name;
    private final Key species;
    private Optional<Key> faction;
    private Optional<Key> profession;
    private Optional<UUID> home;
    private final Personality personality;
    private final Mind mind;
    private Location location;
    private final long bornTick;
    private float health;
    private boolean alive;
    private final Inventory inventory;
    private final Needs needs;
    /** Experiência de luta (inimigos derrotados, batalhas vencidas): sobe a patente e o equipamento de quem luta. */
    private int veterancy;
    /** O que sabe de magia (arcana e magias aprendidas). Vazio para quem nunca estudou. */
    private dev.aetherfall.lwe.sim.magic.Grimoire grimoire = new dev.aetherfall.lwe.sim.magic.Grimoire();

    public Persona(UUID id, String name, Key species, Optional<Key> faction, Optional<Key> profession,
                   Optional<UUID> home, Personality personality, Mind mind, Location location,
                   long bornTick, float health, boolean alive, Inventory inventory, Needs needs) {
        this.id = id;
        this.name = name;
        this.species = species;
        this.faction = faction;
        this.profession = profession;
        this.home = home;
        this.personality = personality;
        this.mind = mind;
        this.location = location;
        this.bornTick = bornTick;
        this.health = health;
        this.alive = alive;
        this.inventory = inventory;
        this.needs = needs;
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public Key species() { return species; }
    public Optional<Key> faction() { return faction; }
    public Optional<Key> profession() { return profession; }
    public Optional<UUID> home() { return home; }
    public Personality personality() { return personality; }
    public Mind mind() { return mind; }
    public Location location() { return location; }
    public long bornTick() { return bornTick; }
    public float health() { return health; }
    public boolean alive() { return alive; }
    /** O que a Persona carrega consigo. */
    public Inventory inventory() { return inventory; }
    public Needs needs() { return needs; }

    public Subject asSubject() {
        return Subject.persona(id);
    }

    public int veterancy() { return veterancy; }
    public dev.aetherfall.lwe.sim.magic.Grimoire grimoire() { return grimoire; }
    public void addVeterancy(int points) { this.veterancy = Math.max(0, this.veterancy + points); }

    public void rename(String name) { this.name = name; }
    public void setFaction(Optional<Key> faction) { this.faction = faction; }
    public void setProfession(Optional<Key> profession) { this.profession = profession; }
    public void setHome(Optional<UUID> home) { this.home = home; }
    public void setHealth(float health) { this.health = Math.max(0, Math.min(1, health)); }

    /** Só o {@link PersonaRegistry} move Personas, para manter o índice espacial correto. */
    void setLocation(Location location) { this.location = location; }

    void markDead() {
        this.alive = false;
        this.health = 0;
    }

    @Override
    public String toString() {
        return name + " (" + species + ", " + faction.map(Key::toString).orElse("sem facção") + ", " + id + ")";
    }
}
