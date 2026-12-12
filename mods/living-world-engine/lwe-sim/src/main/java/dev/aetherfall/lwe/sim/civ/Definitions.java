package dev.aetherfall.lwe.sim.civ;

import dev.aetherfall.lwe.sim.life.ProfessionDef;

import dev.aetherfall.lwe.sim.id.Key;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Conjunto imutável das definições carregadas dos datapacks: espécies, facções e civilizações.
 * Use {@link #builder()} e depois {@link Builder#build()}, que valida as referências cruzadas.
 */
public final class Definitions {
    public static final Definitions EMPTY = new Definitions(Map.of(), Map.of(), Map.of(), Map.of(), List.of());

    private final Map<Key, SpeciesDef> species;
    private final Map<Key, FactionDef> factions;
    private final Map<Key, CivilizationDef> civilizations;
    private final Map<Key, ProfessionDef> professions;
    private final List<String> problems;

    private Definitions(Map<Key, SpeciesDef> species, Map<Key, FactionDef> factions,
                        Map<Key, CivilizationDef> civilizations, Map<Key, ProfessionDef> professions,
                        List<String> problems) {
        this.professions = Collections.unmodifiableMap(professions);
        this.species = Collections.unmodifiableMap(species);
        this.factions = Collections.unmodifiableMap(factions);
        this.civilizations = Collections.unmodifiableMap(civilizations);
        this.problems = List.copyOf(problems);
    }

    public Optional<SpeciesDef> species(Key id) {
        return Optional.ofNullable(species.get(id));
    }

    public Optional<FactionDef> faction(Key id) {
        return Optional.ofNullable(factions.get(id));
    }

    public Optional<CivilizationDef> civilization(Key id) {
        return Optional.ofNullable(civilizations.get(id));
    }

    public Optional<ProfessionDef> profession(Key id) {
        return Optional.ofNullable(professions.get(id));
    }

    public Collection<ProfessionDef> allProfessions() {
        return professions.values();
    }

    public Collection<SpeciesDef> allSpecies() {
        return species.values();
    }

    public Collection<FactionDef> allFactions() {
        return factions.values();
    }

    public Collection<CivilizationDef> allCivilizations() {
        return civilizations.values();
    }

    /** Facções que declaram pertencer à civilização. */
    public List<FactionDef> factionsOf(Key civilization) {
        List<FactionDef> out = new ArrayList<>();
        for (FactionDef f : factions.values()) {
            if (f.civilization().filter(civilization::equals).isPresent()) out.add(f);
        }
        return out;
    }

    /** Problemas encontrados na validação; entradas com problema foram descartadas. */
    public List<String> problems() {
        return problems;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<Key, SpeciesDef> species = new TreeMap<>();
        private final Map<Key, FactionDef> factions = new TreeMap<>();
        private final Map<Key, CivilizationDef> civilizations = new TreeMap<>();
        private final Map<Key, ProfessionDef> professions = new TreeMap<>();
        private final List<String> problems = new ArrayList<>();

        public Builder species(SpeciesDef def) {
            if (species.put(def.id(), def) != null) problems.add("Espécie repetida (a última venceu): " + def.id());
            return this;
        }

        public Builder faction(FactionDef def) {
            if (factions.put(def.id(), def) != null) problems.add("Facção repetida (a última venceu): " + def.id());
            return this;
        }

        public Builder civilization(CivilizationDef def) {
            if (civilizations.put(def.id(), def) != null) problems.add("Civilização repetida (a última venceu): " + def.id());
            return this;
        }

        public Builder profession(ProfessionDef def) {
            if (professions.put(def.id(), def) != null) problems.add("Profissão repetida (a última venceu): " + def.id());
            return this;
        }

        public Builder problem(String message) {
            problems.add(message);
            return this;
        }

        public Definitions build() {
            Map<Key, FactionDef> valid = new TreeMap<>();
            for (FactionDef f : factions.values()) {
                if (f.civilization().isPresent() && !civilizations.containsKey(f.civilization().get())) {
                    problems.add("Facção " + f.id() + " aponta para a civilização inexistente " + f.civilization().get() + "; facção ignorada");
                    continue;
                }
                List<Key> unknown = f.allowedSpecies().stream().filter(s -> !species.containsKey(s)).toList();
                if (!unknown.isEmpty()) {
                    problems.add("Facção " + f.id() + " aceita espécies inexistentes " + unknown + "; facção ignorada");
                    continue;
                }
                List<Key> instinctive = f.allowedSpecies().stream().filter(s -> !species.get(s).sentient()).toList();
                if (!instinctive.isEmpty()) {
                    problems.add("Facção " + f.id() + " aceita criaturas instintivas " + instinctive + "; facção ignorada");
                    continue;
                }
                valid.put(f.id(), f);
            }
            for (SpeciesDef s : species.values()) {
                for (Key p : s.professions()) {
                    if (!professions.containsKey(p)) problems.add("Espécie " + s.id() + " cita a profissão inexistente " + p + " (será ignorada)");
                }
            }
            return new Definitions(new TreeMap<>(species), valid, new TreeMap<>(civilizations), new TreeMap<>(professions), problems);
        }
    }
}
