package dev.aetherfall.lwe.sim.reputation;

import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.persona.PersonaRegistry;
import dev.aetherfall.lwe.sim.settlement.Communities;
import dev.aetherfall.lwe.sim.settlement.Group;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * As cinco camadas de relação (seção 4.3):
 * <ol>
 *   <li>individual: a opinião de uma Persona;</li>
 *   <li>grupo: média dos membros de um grupo próximo;</li>
 *   <li>comunidade: média de um assentamento, com o líder pesando mais;</li>
 *   <li>facção: média dos assentamentos da facção, mais os decretos oficiais;</li>
 *   <li>civilização: relação diplomática e a postura oficial mais severa entre suas facções.</li>
 * </ol>
 * As camadas 2 a 5 são calculadas sob demanda e guardadas em cache até o dia virar ou algo
 * sobre aquele sujeito mudar. Nada disso roda a cada tick.
 */
public final class ReputationService {
    public static final float LEADER_WEIGHT = 3f;

    private final Supplier<Definitions> defs;
    private final PersonaRegistry personas;
    private final Communities communities;
    private final List<Decree> decrees;
    private final DiplomacyTable diplomacy;
    private final SubjectEpochs epochs;
    private final Map<String, Cached> cache = new HashMap<>();
    private long hits, misses;

    public ReputationService(Supplier<Definitions> defs, PersonaRegistry personas, Communities communities,
                             List<Decree> decrees, DiplomacyTable diplomacy, SubjectEpochs epochs) {
        this.defs = defs;
        this.personas = personas;
        this.communities = communities;
        this.decrees = decrees;
        this.diplomacy = diplomacy;
        this.epochs = epochs;
    }

    /** Camada 1. */
    public Opinion individual(UUID persona, Subject subject, long now) {
        return personas.get(persona).filter(Persona::alive)
                .map(p -> p.mind().opinionOf(subject, p.personality(), now))
                .orElse(Opinion.NONE);
    }

    /** Camada 2. */
    public Opinion group(UUID groupId, Subject subject, long now) {
        return cached("g|" + groupId, subject, now, () -> {
            Optional<Group> g = communities.group(groupId);
            if (g.isEmpty()) return Opinion.NONE;
            return average(new ArrayList<>(g.get().members()), g.get().leader(), subject, now);
        });
    }

    /** Camada 3. */
    public Opinion community(UUID settlementId, Subject subject, long now) {
        return cached("s|" + settlementId, subject, now, () -> {
            Optional<Settlement> s = communities.settlement(settlementId);
            if (s.isEmpty()) return Opinion.NONE;
            return average(s.get().residentList(), s.get().leader(), subject, now);
        });
    }

    /** Camada 4: média dos assentamentos ponderada pela população, mais os decretos. */
    public FactionView faction(Key factionId, Subject subject, long now) {
        Opinion o = cached("f|" + factionId, subject, now, () -> {
            List<Opinion> ops = new ArrayList<>();
            List<Float> ws = new ArrayList<>();
            for (Settlement s : communities.settlements()) {
                if (s.faction().filter(factionId::equals).isEmpty()) continue;
                int pop = s.residents().size();
                if (pop == 0) continue;
                ops.add(community(s.id(), subject, now));
                ws.add((float) pop);
            }
            return Opinion.weightedMean(ops, ws);
        });
        return new FactionView(o, decree(factionId, subject));
    }

    /** Camada 5: postura oficial de uma civilização diante de um sujeito. */
    public CivilizationView civilization(Key civId, Subject subject, long now) {
        List<FactionDef> factions = defs.get().factionsOf(civId);
        List<Opinion> ops = new ArrayList<>();
        List<Float> ws = new ArrayList<>();
        Optional<Decree> strictest = Optional.empty();
        for (FactionDef f : factions) {
            FactionView v = faction(f.id(), subject, now);
            ops.add(v.opinion());
            ws.add(v.opinion().isUnknown() ? 0f : 1f);
            if (v.decree().isPresent() && (strictest.isEmpty() || severity(v.decree().get()) > severity(strictest.get()))) {
                strictest = v.decree();
            }
        }
        Optional<DiplomacyTable.Relation> relation = subject.kind() == Subject.Kind.FACTION
                ? defs.get().faction(subject.key()).flatMap(FactionDef::civilization)
                    .map(other -> diplomacy.get(civId, other, defs.get()))
                : Optional.empty();
        return new CivilizationView(Opinion.weightedMean(ops, ws), strictest, relation);
    }

    public Optional<Decree> decree(Key faction, Subject subject) {
        Decree found = null;
        for (Decree d : decrees) {
            if (d.faction().equals(faction) && d.subject().equals(subject) && (found == null || d.tick() >= found.tick())) found = d;
        }
        return Optional.ofNullable(found);
    }

    public long cacheHits() { return hits; }
    public long cacheMisses() { return misses; }
    public int cacheSize() { return cache.size(); }

    public void clearCache() {
        cache.clear();
    }

    private Opinion average(List<UUID> members, Optional<UUID> leader, Subject subject, long now) {
        List<Opinion> ops = new ArrayList<>(members.size());
        List<Float> ws = new ArrayList<>(members.size());
        for (UUID m : members) {
            Optional<Persona> p = personas.get(m);
            if (p.isEmpty() || !p.get().alive()) continue;
            ops.add(p.get().mind().opinionOf(subject, p.get().personality(), now));
            ws.add(leader.filter(m::equals).isPresent() ? LEADER_WEIGHT : 1f);
        }
        return Opinion.weightedMean(ops, ws);
    }

    private Opinion cached(String scope, Subject subject, long now, Supplier<Opinion> compute) {
        String key = scope + "|" + subject;
        long day = SimTime.day(now);
        long epoch = epochs.of(subject);
        long membership = communities.epoch();
        Cached c = cache.get(key);
        if (c != null && c.day == day && c.epoch == epoch && c.membership == membership) {
            hits++;
            return c.opinion;
        }
        misses++;
        Opinion o = compute.get();
        cache.put(key, new Cached(day, epoch, membership, o));
        return o;
    }

    private static int severity(Decree d) {
        return switch (d.type()) {
            case WANTED -> 4;
            case BANNED -> 3;
            case PROTECTED -> 2;
            case HONORED -> 1;
        };
    }

    public record FactionView(Opinion opinion, Optional<Decree> decree) {}

    public record CivilizationView(Opinion opinion, Optional<Decree> strictestDecree,
                                   Optional<DiplomacyTable.Relation> relation) {}

    private record Cached(long day, long epoch, long membership, Opinion opinion) {}
}
