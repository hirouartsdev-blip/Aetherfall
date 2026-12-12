package dev.aetherfall.lwe.sim.persona;

import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.EpisodicMemory;
import dev.aetherfall.lwe.sim.memory.Mind;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** Cria Personas novas a partir das definições, validando espécie e facção. */
public final class PersonaFactory {
    private final Definitions defs;
    private final int memoryCapacity;

    public PersonaFactory(Definitions defs, int memoryCapacity) {
        this.defs = defs;
        this.memoryCapacity = memoryCapacity;
    }

    public Persona create(String name, Key species, Optional<Key> faction, Location where, long now, RandomGenerator random) {
        SpeciesDef s = defs.species(species)
                .orElseThrow(() -> new IllegalArgumentException("Espécie desconhecida: " + species));
        if (!s.sentient()) throw new IllegalArgumentException("Criaturas instintivas não têm Persona: " + species);
        if (faction.isPresent()) {
            FactionDef f = defs.faction(faction.get())
                    .orElseThrow(() -> new IllegalArgumentException("Facção desconhecida: " + faction.get()));
            if (!f.accepts(species)) {
                throw new IllegalArgumentException("A facção " + f.id() + " não aceita a espécie " + species);
            }
        }
        UUID id = new UUID(random.nextLong(), random.nextLong());
        return new Persona(id, name, species, faction, Optional.empty(), Optional.empty(),
                Personality.roll(s, random), new Mind(new EpisodicMemory(memoryCapacity)), where, now, 1f, true);
    }
}
