package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Forgiveness;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.event.EventBus;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.persona.PersonaFactory;
import dev.aetherfall.lwe.sim.persona.PersonaRegistry;
import dev.aetherfall.lwe.sim.reputation.Decree;
import dev.aetherfall.lwe.sim.reputation.ReputationService;
import dev.aetherfall.lwe.sim.reputation.SubjectEpochs;
import dev.aetherfall.lwe.sim.rumor.Courier;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.rumor.RumorBook;
import dev.aetherfall.lwe.sim.rumor.RumorKnowledge;
import dev.aetherfall.lwe.sim.settlement.Communities;
import dev.aetherfall.lwe.sim.settlement.Group;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * A raiz da simulação: junta os dados persistidos, as definições e os serviços, e é o único
 * caminho para mudar memória, boatos e pertencimento. Assim os caches de reputação ficam sempre
 * corretos e os eventos de domínio são sempre publicados.
 *
 * <p>Não é thread-safe: tudo roda na thread do servidor, dentro do orçamento do agendador.
 */
public final class WorldSim {
    private volatile Definitions defs;
    private SimConfig config;
    private final WorldData data;
    private final EventBus bus = new EventBus();
    private final SubjectEpochs epochs = new SubjectEpochs();
    private final ReputationService reputation;
    private final BudgetScheduler scheduler;
    /** Conversas já feitas hoje por Persona: [dia, quantidade]. Não precisa ser salvo. */
    private final Map<UUID, long[]> talksToday = new HashMap<>();
    private int gossipCursor;
    private int forgivenessCursor;
    private long gossipDay = Long.MIN_VALUE;
    private long forgivenessDay = Long.MIN_VALUE;

    public WorldSim(Definitions defs, SimConfig config, WorldData data, BudgetScheduler scheduler) {
        this.defs = defs;
        this.config = config;
        this.data = data;
        this.scheduler = scheduler;
        data.personas.setLimit(config.maxPersonas());
        this.reputation = new ReputationService(() -> this.defs, data.personas, data.communities, data.decrees,
                data.diplomacy, epochs);
        scheduler.register("livingworld:couriers", 20, 0, (tick, budget) -> {
            deliverCouriers(tick);
            return true;
        });
        scheduler.register("livingworld:gossip", 200, 7, this::gossipSlice);
        scheduler.register("livingworld:forgiveness", 1200, 13, this::forgivenessSlice);
        scheduler.register("livingworld:rumor-gc", SimTime.TICKS_PER_DAY, 101, (tick, budget) -> {
            data.rumors.collectGarbage();
            return true;
        });
    }

    // ------------------------------------------------------------------ acesso

    public Definitions definitions() { return defs; }
    public SimConfig config() { return config; }
    public WorldData data() { return data; }
    public PersonaRegistry personas() { return data.personas; }
    public Communities communities() { return data.communities; }
    public RumorBook rumors() { return data.rumors; }
    public DiplomacyTable diplomacy() { return data.diplomacy; }
    public List<Decree> decrees() { return java.util.Collections.unmodifiableList(data.decrees); }
    public ReputationService reputation() { return reputation; }
    public EventBus bus() { return bus; }
    public BudgetScheduler scheduler() { return scheduler; }

    /** Troca as definições (recarga de datapack). Caches de reputação são descartados. */
    public void setDefinitions(Definitions defs) {
        this.defs = defs;
        reputation.clearCache();
    }

    public void setConfig(SimConfig config) {
        this.config = config;
        data.personas.setLimit(config.maxPersonas());
    }

    // ------------------------------------------------------------------ Personas

    /** Cria e registra uma Persona; vazio se o limite de Personas foi atingido. */
    public Optional<Persona> createPersona(String name, Key species, Optional<Key> faction, Location where, long now) {
        SplittableRandom random = new SplittableRandom(data.seed ^ now * 0x9E3779B97F4A7C15L ^ data.personas.size());
        Persona p = new PersonaFactory(defs, config.memoryCapacity()).create(name, species, faction, where, now, random);
        if (!data.personas.add(p)) return Optional.empty();
        bus.publish(new SimEvents.PersonaCreated(now, p.id()));
        return Optional.of(p);
    }

    public void killPersona(Persona p, long now) {
        if (!p.alive()) return;
        data.personas.kill(p);
        data.communities.forget(p.id());
        data.rumors.forgetPersona(p.id());
        talksToday.remove(p.id());
        epochs.bumpAll();
        bus.publish(new SimEvents.PersonaDied(now, p.id()));
    }

    public void movePersona(Persona p, Location to) {
        data.personas.move(p, to);
    }

    public boolean moveIn(Settlement s, Persona p) {
        p.setHome(Optional.of(s.id()));
        return data.communities.moveIn(s, p.id());
    }

    public boolean join(Group g, Persona p) {
        return data.communities.join(g, p.id());
    }

    // ------------------------------------------------------------------ memória

    /** Única porta de entrada para lembranças: mantém caches e eventos corretos. */
    public void remember(Persona p, Episode e, long now) {
        if (!p.alive()) return;
        p.mind().remember(e, p.personality(), now);
        epochs.bump(e.actor());
        bus.publish(new SimEvents.MemoryChanged(now, p.id(), e.actor()));
    }

    public float forgive(Persona p, Subject subject, long now) {
        float amount = Forgiveness.consider(p.mind(), subject, p.personality(), now);
        if (amount > 0) {
            epochs.bump(subject);
            bus.publish(new SimEvents.Forgave(now, p.id(), subject, amount));
        }
        return amount;
    }

    public void decree(Decree d) {
        data.decrees.removeIf(x -> x.faction().equals(d.faction()) && x.subject().equals(d.subject()));
        data.decrees.add(d);
        epochs.bump(d.subject());
    }

    // ------------------------------------------------------------------ boatos

    /** Quão perto do ouvinte estava a vítima do fato. */
    public Closeness closeness(Persona listener, Rumor r) {
        Subject v = r.victim();
        switch (v.kind()) {
            case PERSONA -> {
                UUID victim = v.uuid();
                if (victim.equals(listener.id())) return Closeness.SELF;
                for (Group g : data.communities.groupsOf(listener.id())) {
                    if (g.members().contains(victim)) return g.kind() == Group.Kind.FAMILY ? Closeness.KIN : Closeness.GROUP;
                }
            }
            case SETTLEMENT -> {
                if (listener.home().filter(v.uuid()::equals).isPresent()) return Closeness.COMMUNITY;
            }
            case FACTION -> {
                if (listener.faction().filter(v.key()::equals).isPresent()) return Closeness.FACTION;
            }
            case PLAYER -> { }
        }
        if (r.victimSettlement().isPresent() && listener.home().equals(r.victimSettlement())) return Closeness.COMMUNITY;
        if (r.victimFaction().isPresent() && listener.faction().equals(r.victimFaction())) return Closeness.FACTION;
        return Closeness.STRANGER;
    }

    /**
     * Registra um fato presenciado. Só quem estava lá fica sabendo; o resto do mundo depende de
     * conversa, comerciantes e mensageiros.
     */
    public Rumor witness(Rumor fact, Collection<Persona> witnesses, long now) {
        data.rumors.record(fact);
        for (Persona w : witnesses) {
            if (!w.alive()) continue;
            RumorKnowledge k = new RumorKnowledge(fact.id(), 1f, 0, now);
            if (data.rumors.learn(w.id(), k, config.rumorsPerPersona())) {
                bus.publish(new SimEvents.RumorLearned(now, w.id(), fact.id(), 0));
            }
            remember(w, Episode.witnessed(fact.deed(), fact.actor(), closeness(w, fact), fact.tick(),
                    fact.where().orElse(null), fact.intensity()), now);
        }
        return fact;
    }

    /** Ensina uma versão do boato e cria a lembrança correspondente (ouviu dizer). */
    private boolean hear(Persona listener, RumorKnowledge k, long now) {
        if (!listener.alive()) return false;
        Optional<Rumor> r = data.rumors.rumor(k.rumor());
        if (r.isEmpty()) return false;
        if (!data.rumors.learn(listener.id(), k, config.rumorsPerPersona())) return false;
        Rumor fact = r.get();
        if (!fact.actor().equals(listener.asSubject())) {
            remember(listener, Episode.heard(fact.deed(), fact.actor(), closeness(listener, fact), fact.tick(),
                    fact.where().orElse(null), fact.intensity(), k.fidelity()), now);
        }
        bus.publish(new SimEvents.RumorLearned(now, listener.id(), fact.id(), k.hops()));
        return true;
    }

    /**
     * Uma conversa: o falante conta ao ouvinte o boato mais interessante que o ouvinte ainda não
     * sabe (ou sabe pior). Respeita o limite diário de conversas do falante.
     */
    public boolean converse(Persona teller, Persona listener, long now) {
        if (!teller.alive() || !listener.alive() || teller.id().equals(listener.id())) return false;
        if (!spendTalk(teller, now)) return false;
        RumorKnowledge best = null;
        double bestScore = 0;
        for (RumorKnowledge k : data.rumors.knownBy(teller.id())) {
            if (k.fidelity() < config.minRetellFidelity()) continue;
            Optional<RumorKnowledge> theirs = data.rumors.knowledge(listener.id(), k.rumor());
            float passed = k.fidelity() * config.retellRetention();
            if (theirs.isPresent() && theirs.get().fidelity() >= passed) continue;
            Rumor r = data.rumors.rumor(k.rumor()).orElse(null);
            if (r == null) continue;
            double recency = Math.pow(0.5, SimTime.days(Math.max(0, now - r.tick())) / 10.0);
            double score = k.fidelity() * r.intensity() * (0.3 + 0.7 * recency);
            if (score > bestScore) {
                bestScore = score;
                best = k;
            }
        }
        return best != null && hear(listener, best.retold(config.retellRetention(), now), now);
    }

    private boolean spendTalk(Persona p, long now) {
        long day = SimTime.day(now);
        long[] t = talksToday.computeIfAbsent(p.id(), k -> new long[]{day, 0});
        if (t[0] != day) {
            t[0] = day;
            t[1] = 0;
        }
        int cap = 1 + Math.round((config.maxTalksPerDay() - 1) * p.personality().get(dev.aetherfall.lwe.sim.civ.Trait.SOCIABILITY));
        if (t[1] >= cap) return false;
        t[1]++;
        return true;
    }

    /**
     * Envia um comerciante, caravana ou mensageiro levando as notícias que o assentamento de
     * origem conhece. A chegada é calculada pela distância e pela velocidade (blocos por tick).
     */
    public Courier dispatchCourier(Courier.Kind kind, Settlement from, Settlement to, long now,
                                   double blocksPerTick, Optional<Persona> carrier) {
        if (blocksPerTick <= 0) throw new IllegalArgumentException("Velocidade deve ser > 0");
        double distance = from.center().horizontalDistance(to.center());
        if (Double.isInfinite(distance)) throw new IllegalArgumentException("Assentamentos em dimensões diferentes");
        Map<UUID, RumorKnowledge> bestByRumor = new LinkedHashMap<>();
        for (UUID resident : from.residents()) {
            for (RumorKnowledge k : data.rumors.knownBy(resident)) {
                RumorKnowledge cur = bestByRumor.get(k.rumor());
                if (cur == null || k.fidelity() > cur.fidelity()) bestByRumor.put(k.rumor(), k);
            }
        }
        if (carrier.isPresent()) {
            for (RumorKnowledge k : data.rumors.knownBy(carrier.get().id())) {
                RumorKnowledge cur = bestByRumor.get(k.rumor());
                if (cur == null || k.fidelity() > cur.fidelity()) bestByRumor.put(k.rumor(), k);
            }
        }
        List<RumorKnowledge> cargo = new ArrayList<>(bestByRumor.values());
        cargo.removeIf(k -> k.fidelity() < config.minRetellFidelity());
        cargo.sort(Comparator.comparingDouble((RumorKnowledge k) -> -k.fidelity()));
        if (cargo.size() > config.courierCargo()) cargo = cargo.subList(0, config.courierCargo());
        long travel = (long) Math.ceil(distance / blocksPerTick);
        UUID id = new UUID(data.seed ^ now, from.id().getLeastSignificantBits() ^ to.id().getMostSignificantBits() ^ System.identityHashCode(cargo));
        Courier c = new Courier(id, kind, from.id(), to.id(), now, now + travel, cargo, carrier.map(Persona::id));
        data.rumors.dispatch(c);
        return c;
    }

    /** O mensageiro foi interceptado ou morreu: as notícias que levava se perdem. */
    public boolean intercept(UUID courier, long now) {
        Optional<Courier> c = data.rumors.removeCourier(courier);
        c.ifPresent(x -> bus.publish(new SimEvents.CourierLost(now, x.id())));
        return c.isPresent();
    }

    /** Entrega as notícias dos mensageiros que chegaram. */
    public int deliverCouriers(long now) {
        int delivered = 0;
        for (Courier c : data.rumors.takeArrivals(now)) {
            Optional<Persona> carrier = c.carrier().flatMap(data.personas::get);
            if (c.carrier().isPresent() && (carrier.isEmpty() || !carrier.get().alive())) {
                bus.publish(new SimEvents.CourierLost(now, c.id()));
                continue;
            }
            Optional<Settlement> dest = data.communities.settlement(c.to());
            if (dest.isEmpty()) continue;
            carrier.ifPresent(p -> movePersona(p, dest.get().center()));
            List<UUID> audience = audience(dest.get(), c.arrive());
            int n = 0;
            for (UUID r : audience) {
                Persona listener = data.personas.get(r).orElse(null);
                if (listener == null) continue;
                for (RumorKnowledge k : c.cargo()) {
                    if (hear(listener, k.retold(config.retellRetention(), c.arrive()), c.arrive())) n++;
                }
            }
            delivered += n;
            bus.publish(new SimEvents.CourierArrived(c.arrive(), c.id(), dest.get().id(), n));
        }
        return delivered;
    }

    /** Quem ouve as notícias de quem chega: o líder primeiro, depois moradores sorteados. */
    private List<UUID> audience(Settlement s, long now) {
        List<UUID> residents = s.residentList();
        residents.removeIf(id -> data.personas.get(id).map(p -> !p.alive()).orElse(true));
        List<UUID> out = new ArrayList<>();
        s.leader().filter(residents::contains).ifPresent(out::add);
        SplittableRandom random = new SplittableRandom(data.seed ^ s.id().getMostSignificantBits() ^ now);
        while (out.size() < config.courierAudience() && out.size() < residents.size()) {
            UUID pick = residents.get(random.nextInt(residents.size()));
            if (!out.contains(pick)) out.add(pick);
        }
        return out;
    }

    // ------------------------------------------------------------------ trabalhos periódicos

    /** Conversas do dia dentro de cada assentamento, fatiadas pelo orçamento. */
    private boolean gossipSlice(long tick, Budget budget) {
        long day = SimTime.day(tick);
        if (day != gossipDay) {
            gossipDay = day;
            gossipCursor = 0;
        }
        List<Settlement> all = new ArrayList<>(data.communities.settlements());
        while (gossipCursor < all.size()) {
            if (!budget.hasTime()) return false;
            gossipIn(all.get(gossipCursor), tick);
            gossipCursor++;
        }
        return true;
    }

    /** Uma rodada de conversas num assentamento. */
    public int gossipIn(Settlement s, long now) {
        List<UUID> residents = s.residentList();
        if (residents.size() < 2) return 0;
        SplittableRandom random = new SplittableRandom(data.seed ^ s.id().getLeastSignificantBits() ^ now);
        int told = 0;
        for (UUID id : residents) {
            Persona teller = data.personas.get(id).orElse(null);
            if (teller == null || !teller.alive() || data.rumors.knownBy(id).isEmpty()) continue;
            UUID other = residents.get(random.nextInt(residents.size()));
            Persona listener = data.personas.get(other).orElse(null);
            if (listener != null && converse(teller, listener, now)) told++;
        }
        return told;
    }

    /** Uma vez por dia cada Persona reconsidera perdoar quem a ofendeu. */
    private boolean forgivenessSlice(long tick, Budget budget) {
        long day = SimTime.day(tick);
        if (day == forgivenessDay && forgivenessCursor == 0) return true;
        if (day != forgivenessDay) {
            forgivenessDay = day;
            forgivenessCursor = 0;
        }
        List<Persona> all = new ArrayList<>(data.personas.all());
        while (forgivenessCursor < all.size()) {
            if (!budget.hasTime()) return false;
            Persona p = all.get(forgivenessCursor++);
            if (!p.alive()) continue;
            for (Subject s : p.mind().knownSubjects()) forgive(p, s, tick);
        }
        forgivenessCursor = 0;
        return true;
    }
}
