package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.life.*;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.function.LongUnaryOperator;
import java.util.function.Predicate;

import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.economy.EconomyConfig;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.sim.economy.FoodBook;
import dev.aetherfall.lwe.sim.economy.SettlementEconomy;
import dev.aetherfall.lwe.sim.economy.StockReason;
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
import java.util.EnumMap;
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
    /** Quanto da vida volta por hora a quem está alimentado (fora do corpo). */
    public static final float HEAL_PER_HOUR = 0.015f;

    private volatile Definitions defs;
    private SimConfig config;
    private final WorldData data;
    private final EventBus bus = new EventBus();
    private final SubjectEpochs epochs = new SubjectEpochs();
    private final ReputationService reputation;
    private final BudgetScheduler scheduler;
    /** Conversas já feitas hoje por Persona: [dia, quantidade]. Não precisa ser salvo. */
    private final Map<UUID, long[]> talksToday = new HashMap<>();
    private long creations;
    private int gossipCursor;
    private int forgivenessCursor;
    private long forgivenessDay = Long.MIN_VALUE;
    private LifeConfig lifeConfig = LifeConfig.DEFAULT;
    private ItemCatalog catalog = ItemCatalog.EMPTY;
    /** Relógio do mundo (dayTime do Minecraft). Nos testes, igual ao tick. */
    private LongUnaryOperator dayTime = tick -> tick;
    /** Personas com corpo no mundo: elas comem pela IA do corpo, não pela simulação abstrata. */
    private Predicate<UUID> embodied = id -> false;
    /** Último tick em que as necessidades de cada Persona foram atualizadas. Não precisa ser salvo. */
    private final Object2LongOpenHashMap<UUID> lastLife = new Object2LongOpenHashMap<>();
    private List<Persona> lifeRound = List.of();
    private int lifeCursor;
    private FoodBook foodBook = FoodBook.EMPTY;
    private List<GatherDef> gatherables = List.of();
    private dev.aetherfall.lwe.sim.build.Blueprints blueprints = dev.aetherfall.lwe.sim.build.Blueprints.EMPTY;
    private EconomyConfig economyConfig = EconomyConfig.DEFAULT;
    /** Créditos de trabalho de cada assentamento (não precisa ser salvo: no máximo um dia se perde). */
    private final Map<UUID, SettlementEconomy> economies = new HashMap<>();
    private final Object2LongOpenHashMap<UUID> lastEconomy = new Object2LongOpenHashMap<>();
    private List<Settlement> economyRound = List.of();
    private int economyCursor;
    private final WarService war;
    private final MiningService mining;
    private final VillageService villages = new VillageService(this);
    private final LifeService life = new LifeService(this);
    private final dev.aetherfall.lwe.sim.magic.MagicService magic = new dev.aetherfall.lwe.sim.magic.MagicService(this);
    private final TradeService trade = new TradeService(this);
    private dev.aetherfall.lwe.sim.chronicle.ChronicleService chronicle;
    private dev.aetherfall.lwe.sim.request.RequestService requests;
    private dev.aetherfall.lwe.sim.explore.ExplorationService exploration;
    private dev.aetherfall.lwe.sim.justice.JusticeService justice;
    private final dev.aetherfall.lwe.sim.leader.LeaderService leaders = new dev.aetherfall.lwe.sim.leader.LeaderService(this);
    /** Caravanas, patrulhas e diplomacia (área C: economia e diplomacia). */
    private final dev.aetherfall.lwe.sim.caravan.CaravanService caravans;
    private final HighwayService highways = new HighwayService(this);
    private final WallService walls = new WallService(this);
    private final dev.aetherfall.lwe.sim.diplomacy.DiplomacyService diplomacyService;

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
        scheduler.register("livingworld:life", 1000, 3, this::lifeSlice);
        scheduler.register("livingworld:economy", 1000, 5, this::economySlice);
        this.war = new WarService(this, data.war);
        scheduler.register("livingworld:war-bands", 200, 11, war::bandsSlice);
        scheduler.register("livingworld:war-council", 1000, 17, war::councilSlice);
        this.mining = new MiningService(this, data.expeditions);
        scheduler.register("livingworld:mining-groups", 200, 19, mining::slice);
        scheduler.register("livingworld:mining-council", 1000, 23, mining::councilSlice);
        this.chronicle = new dev.aetherfall.lwe.sim.chronicle.ChronicleService(this, data.chronicle);
        scheduler.register("livingworld:chronicle", 600, 29, chronicle::slice);
        this.requests = new dev.aetherfall.lwe.sim.request.RequestService(this, data.requests);
        scheduler.register("livingworld:requests", 1200, 31, requests::slice);
        scheduler.register("livingworld:leaders", 1200, 37, leaders::slice);
        this.exploration = new dev.aetherfall.lwe.sim.explore.ExplorationService(this, data.exploration);
        scheduler.register("livingworld:exploration", 1200, 41, exploration::slice);
        this.justice = new dev.aetherfall.lwe.sim.justice.JusticeService(this, data.justice);
        scheduler.register("livingworld:justice", 200, 59, justice::slice);
        this.caravans = new dev.aetherfall.lwe.sim.caravan.CaravanService(this, data.caravans);
        scheduler.register("livingworld:caravan-road", 200, 43, caravans::roadSlice);
        scheduler.register("livingworld:caravan-council", 1000, 47, caravans::councilSlice);
        this.diplomacyService = new dev.aetherfall.lwe.sim.diplomacy.DiplomacyService(this, data.relations);
        scheduler.register("livingworld:diplomacy", 1000, 53, diplomacyService::slice);
        new dev.aetherfall.lwe.sim.diplomacy.ChronicleBridge(this); // caravanas e diplomacia na crônica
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
    public WarService war() { return war; }
    public MiningService mining() { return mining; }
    public VillageService villages() { return villages; }
    /** Família, túmulos, mudanças, feira e festas. */
    public LifeService life() { return life; }
    public dev.aetherfall.lwe.sim.magic.MagicService magic() { return magic; }
    /** Crônica do mundo: registrar acontecimentos e saber quem já ouviu falar deles. */
    public dev.aetherfall.lwe.sim.chronicle.ChronicleService chronicle() { return chronicle; }
    /** Pedidos dos NPCs aos jogadores. */
    public dev.aetherfall.lwe.sim.request.RequestService requests() { return requests; }
    /** Líderes dos povoados e o rumo que dão a eles. */
    public dev.aetherfall.lwe.sim.leader.LeaderService leaders() { return leaders; }
    /** Expedições de exploração. */
    public dev.aetherfall.lwe.sim.explore.ExplorationService exploration() { return exploration; }
    /** Multas e cobranças. */
    public dev.aetherfall.lwe.sim.justice.JusticeService justice() { return justice; }
    public dev.aetherfall.lwe.sim.caravan.CaravanService caravans() { return caravans; }
    /** Estradas entre vilas amigas (item 2.4). */
    public HighwayService highways() { return highways; }
    /** Muralhas das vilas. */
    public WallService walls() { return walls; }
    public dev.aetherfall.lwe.sim.diplomacy.DiplomacyService diplomacyService() { return diplomacyService; }
    /** Hora do relógio do mundo (dayTime do Minecraft) num tick. */
    public long dayTimeOf(long tick) { return dayTime.applyAsLong(tick); }
    /** Se a Persona está fora de casa (tropa, mineração, exploração, caravana). */
    public boolean isAway(UUID persona) {
        if (isAwayElsewhere(persona)) return true;
        for (Predicate<UUID> h : awayChecks) if (h.test(persona)) return true;
        return false;
    }

    /** Outros módulos que também tiram a Persona de casa (festa dos Goblins...). */
    private final java.util.List<Predicate<UUID>> awayChecks = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Junta uma regra de "fora de casa" (o módulo é dono dela; a simulação só pergunta). */
    public void addAwayCheck(Predicate<UUID> check) { awayChecks.add(check); }

    /** Fora de casa pelos serviços da própria simulação (sem os módulos de {@link #addAwayCheck}). */
    public boolean isAwayElsewhere(UUID persona) {
        return war.bandOf(persona).isPresent() || mining.of(persona).isPresent()
                || exploration != null && exploration.away(persona) || caravans.of(persona).isPresent()
                || justice != null && justice.away(persona) || life.migrating(persona);
    }
    /** Se a Persona tem corpo no mundo agora. */
    public boolean isEmbodied(UUID persona) { return embodied.test(persona); }

    /** Troca as definições (recarga de datapack). Caches de reputação são descartados. */
    public void setDefinitions(Definitions defs) {
        this.defs = defs;
        reputation.clearCache();
    }

    public void setConfig(SimConfig config) {
        this.config = config;
        data.personas.setLimit(config.maxPersonas());
    }

    public LifeConfig lifeConfig() { return lifeConfig; }
    public void setLifeConfig(LifeConfig c) { this.lifeConfig = c; }
    public ItemCatalog catalog() { return catalog; }
    public void setCatalog(ItemCatalog c) { this.catalog = c; }
    public void setDayTime(LongUnaryOperator dayTimeOfTick) { this.dayTime = dayTimeOfTick; }
    public void setEmbodied(Predicate<UUID> embodied) { this.embodied = embodied; }

    // ------------------------------------------------------------------ Personas

    /** Cria e registra uma Persona; vazio se o limite de Personas foi atingido. */
    public Optional<Persona> createPersona(String name, Key species, Optional<Key> faction, Location where, long now) {
        // A semente combina o mundo, o tick e um contador que só cresce: duas Personas criadas no
        // mesmo tick nunca repetem a semente, mesmo que alguém tenha sido removido entre elas.
        PersonaFactory factory = new PersonaFactory(defs, config.memoryCapacity());
        long salt = ++creations;
        Persona p;
        int attempt = 0;
        do {
            SplittableRandom random = new SplittableRandom(data.seed ^ now * 0x9E3779B97F4A7C15L
                    ^ salt * 0xBF58476D1CE4E5B9L ^ attempt * 0x94D049BB133111EBL);
            p = factory.create(name, species, faction, where, now, random);
        } while (data.personas.get(p.id()).isPresent() && ++attempt < 16);
        if (data.personas.get(p.id()).isPresent() || !data.personas.add(p)) return Optional.empty();
        bus.publish(new SimEvents.PersonaCreated(now, p.id()));
        return Optional.of(p);
    }

    public void killPersona(Persona p, long now) {
        if (!p.alive()) return;
        life.died(p, now);
        data.personas.kill(p);
        data.communities.forget(p.id());
        data.rumors.forgetPersona(p.id());
        talksToday.remove(p.id());
        lastLife.removeLong(p.id());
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

    /** O assentamento deixa de existir; os moradores continuam vivos, mas sem casa. */
    public void abandonSettlement(Settlement s) {
        for (UUID id : s.residentList()) {
            data.personas.get(id).filter(p -> p.home().filter(s.id()::equals).isPresent())
                    .ifPresent(p -> p.setHome(Optional.empty()));
        }
        data.communities.removeSettlement(s.id());
        epochs.bumpAll();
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

    /**
     * Uma rodada de conversas em todos os assentamentos, fatiada pelo orçamento. Roda várias vezes
     * por dia; quem fala muito esbarra no limite diário de conversas de cada Persona.
     */
    private boolean gossipSlice(long tick, Budget budget) {
        List<Settlement> all = new ArrayList<>(data.communities.settlements());
        while (gossipCursor < all.size()) {
            if (!budget.hasTime()) return false;
            gossipIn(all.get(gossipCursor), tick);
            gossipCursor++;
        }
        gossipCursor = 0;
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

    // ------------------------------------------------------------------ vida diária

    public Optional<ProfessionDef> professionOf(Persona p) {
        return p.profession().flatMap(defs::profession);
    }

    /** Troca a profissão; recusa se a espécie não exerce essa profissão ou se ela não existe. */
    public boolean assignProfession(Persona p, Key profession) {
        boolean allowed = defs.profession(profession).isPresent()
                && defs.species(p.species()).map(s -> s.professions().contains(profession)).orElse(false);
        if (allowed) p.setProfession(Optional.of(profession));
        return allowed;
    }

    public Schedule scheduleOf(Persona p) {
        return professionOf(p).map(ProfessionDef::schedule).orElse(Schedule.DEFAULT);
    }

    public Optional<Settlement> homeOf(Persona p) {
        return p.home().flatMap(data.communities::settlement);
    }

    /** Se há comida ao alcance: no que a Persona carrega ou no estoque do assentamento dela. */
    public boolean hasFood(Persona p) {
        if (p.inventory().first(catalog::isFood) != null) return true;
        return homeOf(p).map(s -> s.stockpile().first(catalog::isFood) != null).orElse(false);
    }

    /** Atividade da Persona agora. A mesma regra vale para o corpo e para a simulação distante. */
    /**
     * O que a Persona faz nesta hora de trabalho. Numa vila pequena (acampamento e aldeia), quem não é
     * guarda, coletor nem construtor continua com o seu ofício, mas passa metade das horas ajudando a
     * erguer a vila: buscando material ou na obra. Numa fome de verdade (menos de meia reserva), cada um
     * fica no seu ofício.
     */
    public Optional<WorkKind> workNow(Persona p, long now) {
        Optional<ProfessionDef> prof = professionOf(p);
        if (prof.isEmpty()) return Optional.empty();
        WorkKind k = prof.get().work();
        Settlement s = homeOf(p).orElse(null);
        if (s == null || !small(s)) return Optional.of(k);
        if (reserveDays(s) < economyConfig.reserveDays() / 2f) return Optional.of(k);
        if (k == WorkKind.BUILD) return Optional.of(builderShift(p, s, now));
        if (!helpsBuild(prof.get())) return Optional.of(k);
        return Optional.of(helpShift(p, s, now, k));
    }

    /** Moradores vivos abaixo disto: vila pequena, todo mundo ajuda a erguê-la. */
    public static final int SMALL_VILLAGE = 12;

    /** Vila pequena: poucos moradores e ainda sem o nível de Vila. */
    public boolean small(Settlement s) {
        if (s.tier().ordinal() > dev.aetherfall.lwe.sim.settlement.SettlementTier.HAMLET.ordinal()) return false;
        int alive = 0;
        for (UUID id : s.residentList()) if (data.personas.get(id).filter(Persona::alive).isPresent() && ++alive >= SMALL_VILLAGE) return false;
        return true;
    }

    /** Este ofício ajuda a erguer a vila quando ela é pequena (guarda, coletor e construtor já trabalham nisso). */
    private static boolean helpsBuild(ProfessionDef prof) {
        WorkKind k = prof.work();
        return !(prof.armed() || k == WorkKind.GATHER || k == WorkKind.BUILD || k == WorkKind.PATROL);
    }

    /**
     * Construtor de vila pequena com a obra parada por falta de material bruto (terra, tronco, areia...):
     * metade das horas ele mesmo vai buscar, em vez de esperar um coletor que talvez nem exista.
     */
    private WorkKind builderShift(Persona p, Settlement s, long now) {
        if (!rawMissing(s, now)) return WorkKind.BUILD;
        long hour = now / 1000;
        return ((hour + (p.id().getLeastSignificantBits() & 1)) & 1) == 0 ? WorkKind.BUILD : WorkKind.GATHER;
    }

    /** Resposta de {@link #rawMissing} por vila, guardada por uma hora (o cálculo abre a lista de materiais). */
    private final Map<UUID, long[]> rawMissingCache = new HashMap<>();

    /** A obra pede algo que se colhe na região e o estoque não tem (no máximo um cálculo por vila por hora). */
    private boolean rawMissing(Settlement s, long now) {
        long hour = Math.floorDiv(now, 1000);
        long[] c = rawMissingCache.get(s.id());
        if (c != null && c[0] == hour) return c[1] != 0;
        boolean v = computeRawMissing(s);
        rawMissingCache.put(s.id(), new long[] {hour, v ? 1 : 0});
        return v;
    }

    private boolean computeRawMissing(Settlement s) {
        var active = s.activeBuilding().orElse(null);
        if (active == null) return false;
        SettlementEconomy econ = economyOf(s);
        Map<Key, Integer> demand = blueprints.expand(new LinkedHashMap<>(active.remaining()), k -> s.stockpile().count(k), econ::isRaw, here(s));
        for (var e : demand.entrySet()) {
            if (!econ.isRaw(e.getKey())) continue;
            if (gatherables.stream().noneMatch(g -> !g.mined() && g.item().equals(e.getKey()))) continue;
            if (e.getValue() > 0) return true;   // expand já desconta o que está guardado
        }
        return false;
    }

    /** Metade das horas no ofício; na outra metade, obra (com uma em andamento) ou coleta, alternando. */
    private static WorkKind helpShift(Persona p, Settlement s, long now, WorkKind own) {
        long hour = now / 1000;
        if (((hour + (p.id().getLeastSignificantBits() & 1)) & 1) == 0) return own;
        boolean building = s.activeBuilding().isPresent() || s.buildings().stream().anyMatch(b -> b.toPlace() > 0);
        return building && (hour / 2) % 2 == 0 ? WorkKind.BUILD : WorkKind.GATHER;
    }

    public Activity activityOf(Persona p, long now) {
        int hour = Routine.hourOf(dayTime.applyAsLong(now));
        Activity base = Routine.decide(scheduleOf(p), p.needs(), hour, Routine.personalShift(p.id()), hasFood(p));
        return life.adjust(p, base, hour, now); // festa, feira, criança brincando
    }

    /**
     * Come até matar a fome ou acabar a comida: primeiro o que carrega, depois o estoque de casa.
     * Devolve os pontos de comida consumidos.
     */
    public int eat(Persona p, long now) {
        int eaten = 0;
        for (int n = 0; n < lifeConfig.maxItemsPerMeal() && p.needs().hunger() > 0.1f; n++) {
            Key food = p.inventory().best(catalog::nutrition);
            if (food != null) {
                p.inventory().remove(food, 1);
            } else {
                Optional<Settlement> home = homeOf(p);
                if (home.isEmpty()) break;
                food = home.get().stockpile().best(catalog::nutrition);
                if (food == null || stockOut(home.get(), food, 1, StockReason.CONSUMED, now) == 0) break;
            }
            int points = catalog.nutrition(food);
            eaten += points;
            p.needs().setHunger(p.needs().hunger() - points / lifeConfig.nutritionScale());
        }
        return eaten;
    }

    // ------------------------------------------------------------------ estoque (com livro-caixa)

    /** Guarda no estoque do assentamento e lança no livro. Devolve quanto coube. */
    public int stockIn(Settlement s, Key item, int amount, StockReason reason, long now) {
        item = aliases.getOrDefault(item, item);
        int in = s.stockpile().add(item, amount);
        s.ledger().record(now, item, in, reason);
        return in;
    }

    /** Tira do estoque do assentamento e lança no livro. Devolve quanto saiu. */
    public int stockOut(Settlement s, Key item, int amount, StockReason reason, long now) {
        int out = s.stockpile().remove(item, amount);
        s.ledger().record(now, item, -out, reason);
        return out;
    }

    /** Atualiza as necessidades de uma Persona até {@code now}. */
    public void live(Persona p, long now) {
        if (!p.alive()) return;
        long last = lastLife.getOrDefault(p.id(), Long.MIN_VALUE);
        lastLife.put(p.id(), now);
        if (last == Long.MIN_VALUE || now <= last) return;
        float hours = Math.min(24f, (now - last) / 1000f);
        Needs needs = p.needs();
        Activity act = activityOf(p, now);
        needs.setHunger(needs.hunger() + lifeConfig.hungerPerHour() * hours);
        if (act == Activity.SLEEP) needs.setFatigue(needs.fatigue() - lifeConfig.restPerSleepHour() * hours);
        else needs.setFatigue(needs.fatigue() + lifeConfig.fatiguePerAwakeHour() * hours);
        if (!embodied.test(p.id()) && (act == Activity.EAT || needs.hunger() >= Needs.HUNGRY)) eat(p, now);
        if (!embodied.test(p.id()) && !needs.starving() && needs.hunger() < Needs.HUNGRY && p.health() < 1f) {
            // Ferida sara devagar com comida (o dobro dormindo): uns dois dias para quem quase morreu.
            p.setHealth(p.health() + HEAL_PER_HOUR * hours * (act == Activity.SLEEP ? 2f : 1f));
        }
        if (needs.starving()) {
            p.setHealth(p.health() - lifeConfig.starvationPerHour() * hours);
            if (p.health() <= 0f) {
                bus.publish(new SimEvents.Starved(now, p.id()));
                killPersona(p, now);
            }
        }
    }

    // ------------------------------------------------------------------ economia de comida

    public FoodBook foodBook() { return foodBook; }

    /** Um criador trouxe de verdade um animal selvagem para o cercado (corpo com guia, perto de um jogador). */
    public void herdCaptured(Settlement s, Key animal, long now) {
        s.farm().herdOrCreate(animal).addAdult();
        bus.publish(new SimEvents.AnimalCaptured(now, s.id(), animal));
    }

    /** Um animal do cercado morreu no mundo (alguém matou, caiu, queimou): sai do rebanho. */
    public void herdLost(Settlement s, Key animal, long now) {
        var h = s.farm().herdOrCreate(animal);
        if (h.adults() > 0) h.removeAdult();
    }
    public void setFoodBook(FoodBook book) { this.foodBook = book; economies.clear(); }
    public List<GatherDef> gatherables() { return gatherables; }
    public dev.aetherfall.lwe.sim.build.Blueprints blueprints() { return blueprints; }
    public void setBlueprints(dev.aetherfall.lwe.sim.build.Blueprints b) { this.blueprints = b; economies.clear(); }
    public void setGatherables(List<GatherDef> g) {
        this.gatherables = List.copyOf(g);
        economies.clear();
        Map<Key, Key> a = new HashMap<>();
        for (GatherDef d : gatherables) {
            if (d.food()) continue;
            for (String b : d.blocks()) {
                if (!b.endsWith("_branch") || b.startsWith("#") || !b.contains(":")) continue;
                Key k = Key.parse(b);
                if (!k.equals(d.item())) a.putIfAbsent(k, d.item());
            }
        }
        aliases = Map.copyOf(a);
    }

    /**
     * Galho do Dynamic Trees que chega ao estoque vira o tronco dele (cada galho ocupava uma pilha à toa: teste no
     * pack, 2026-12-17, Vau das Pedras com 27/27 pilhas e a casa parada sem lugar para o tronco de lariço).
     */
    private Map<Key, Key> aliases = Map.of();
    public EconomyConfig economyConfig() { return economyConfig; }
    public void setEconomyConfig(EconomyConfig c) { this.economyConfig = c; economies.clear(); }

    /**
     * O que um grupo traz ao fundar um assentamento: um punhado de sementes de cada lavoura conhecida
     * e {@code days} dias de {@code provision} para os moradores atuais (no mínimo uma pilha). Tudo
     * entra no livro-caixa como coletado, para a conta fechar desde o primeiro dia.
     */
    public void foundingKit(Settlement s, Key provision, int days, long now) {
        for (var crop : foodBook.crops()) stockIn(s, crop.seed(), 16, StockReason.GATHERED, now);
        int points = Math.max(1, catalog.nutrition(provision));
        int people = (int) s.residentList().stream().filter(id -> data.personas.get(id).filter(Persona::alive).isPresent()).count();
        int need = (int) Math.ceil(people * days * dailyFoodPoints() / points);
        stockIn(s, provision, Math.max(64, need), StockReason.GATHERED, now);
        // Um pequeno caixa para começar a comerciar (a moeda das vilas é a esmeralda).
        stockIn(s, dev.aetherfall.lwe.sim.economy.Treasury.EMERALD, dev.aetherfall.lwe.sim.economy.Treasury.FOUNDING, StockReason.GATHERED, now);
    }

    /** Pontos de comida que um NPC come por dia (pão = 5). */
    public float dailyFoodPoints() {
        return lifeConfig.hungerPerHour() * 24f * lifeConfig.nutritionScale();
    }

    public SettlementEconomy.Stock stockOf(Settlement s, long now) {
        return new SettlementEconomy.Stock() {
            public int count(Key item) { return s.stockpile().count(item); }
            public int in(Key item, int amount, StockReason reason) { return stockIn(s, item, amount, reason, now); }
            public int out(Key item, int amount, StockReason reason) { return stockOut(s, item, amount, reason, now); }
            public Iterable<Key> items() { return new ArrayList<>(s.stockpile().items()); }
            public int freeSlots() { return s.stockpile().slots() - s.stockpile().usedSlots(); }
        };
    }

    public float reserveDays(Settlement s) {
        int alive = 0;
        for (UUID id : s.residents()) if (data.personas.get(id).filter(Persona::alive).isPresent()) alive++;
        return SettlementEconomy.reserveDays(stockOf(s, 0), catalog, alive, dailyFoodPoints());
    }

    /**
     * Uma hora de trabalho agrícola do assentamento até {@code now}. Conta quem está trabalhando
     * em cada ofício nesta hora (pela rotina de cada um) e entrega à {@link SettlementEconomy}.
     *
     * <p>Limitação atual (até a coleta física da E6c): moradores com corpo também contam aqui,
     * porque o corpo ainda não planta nem cria de verdade; sem isso o assentamento passaria fome
     * só por ter um jogador por perto.
     */
    public SettlementEconomy.Report economyHour(Settlement s, long now) {
        Map<WorkKind, Integer> labor = new EnumMap<>(WorkKind.class);
        boolean helping = small(s) && reserveDays(s) >= economyConfig.reserveDays() / 2f;
        int alive = 0;
        for (UUID id : s.residentList()) {
            Persona p = data.personas.get(id).orElse(null);
            if (p == null || !p.alive()) continue;
            alive++;
            if (activityOf(p, now) != Activity.WORK || isAway(p.id())) continue;
            ProfessionDef prof = professionOf(p).orElse(null);
            if (prof == null) continue;
            WorkKind k = !helping ? prof.work()
                    : prof.work() == WorkKind.BUILD ? builderShift(p, s, now)
                    : helpsBuild(prof) ? helpShift(p, s, now, prof.work()) : prof.work();
            labor.merge(k, 1, Integer::sum);
        }
        // Sem ninguém vivo a vila vira ruína (casas e estoque ficam para um grupo novo ocupar); com gente, deixa de ser.
        if (alive == 0 && !s.abandoned()) s.setEmptySince(now);
        else if (alive > 0 && s.abandoned()) s.setEmptySince(-1);
        SettlementEconomy econ = economyOf(s);
        SplittableRandom random = new SplittableRandom(data.seed ^ s.id().getMostSignificantBits() ^ now);
        SettlementEconomy.Report r = econ.hour(s.farm(), s.buildings(), stockOf(s, now), s.survey(), demandOf(s), labor, alive,
                dailyFoodPoints(), now, random);
        applyBuildings(s);
        life.hour(now); // quem estava de mudança e chegou
        if (!s.abandoned() && now / SimTime.TICKS_PER_DAY != (now - 1000) / SimTime.TICKS_PER_DAY) {
            life.day(s, now, random);
            villages.day(s, now, random);
            trade.day(s, now);
            makeRoom(s, now);
            parkStalled(s, now);
            planBuilding(s, now, random);
            highways.day(s, now);
            walls.day(s, now, random);
            rebalanceJobs(s);
        } else if (!s.abandoned() && s.buildings().stream().allMatch(b -> b.stage() == dev.aetherfall.lwe.sim.build.Building.Stage.DONE)) {
            // Obra acabou no meio do dia: a próxima é escolhida na hora seguinte, não só amanhã (bug A9: a vila
            // ficava até um dia parada com material no estoque esperando a virada do dia para decidir).
            planBuilding(s, now, random);
        }
        return r;
    }

    /** Comerciantes das facções (datapacks). */
    public void setTradeDefinitions(List<dev.aetherfall.lwe.sim.economy.TradeDef> defs) {
        trade.setDefinitions(defs);
        economies.values().forEach(e -> e.addTraded(trade.tradedItems()));
    }
    public List<dev.aetherfall.lwe.sim.economy.TradeDef> tradeDefinitions() { return trade.definitions(); }
    /** A última visita de comerciante a esta vila. */
    public Optional<dev.aetherfall.lwe.sim.economy.TradeBook.Visit> lastTrade(Settlement s) { return data.trade.last(s.id()); }
    /** De onde viria o próximo comerciante (a vila mais perto de cada facção que comercia), para o comando de info. */
    public List<Settlement> tradeSources(Settlement s) {
        List<Settlement> out = new ArrayList<>();
        for (var d : trade.definitions()) trade.source(s, d).ifPresent(out::add);
        return out;
    }
    /** Para testes e administradores: faz o comerciante passar hoje, se houver de onde ele vir. */
    public Optional<dev.aetherfall.lwe.sim.economy.TradeBook.Visit> traderVisit(Settlement s, long now) {
        data.trade.forget(s.id());
        return trade.day(s, now);
    }

    SettlementEconomy economyFor(Settlement s) { return economyOf(s); }

    private SettlementEconomy economyOf(Settlement s) {
        return economies.computeIfAbsent(s.id(), k -> {
            SettlementEconomy e = new SettlementEconomy(foodBook, gatherables, blueprints, catalog, economyConfig);
            e.addTraded(trade.tradedItems());
            return e;
        });
    }

    /** Espécie mais comum entre os moradores vivos (quem decide o estilo das construções). */
    public Optional<Key> dominantSpecies(Settlement s) {
        Map<Key, Integer> n = new HashMap<>();
        for (UUID id : s.residentList()) data.personas.get(id).filter(Persona::alive).ifPresent(p -> n.merge(p.species(), 1, Integer::sum));
        return n.entrySet().stream().max(Map.Entry.<Key, Integer>comparingByValue().thenComparing(e -> e.getKey().toString()))
                .map(Map.Entry::getKey);
    }

    /** Quanto de cada matéria-prima a vila guarda além do que as obras pedem, quando o depósito enche. */
    public static final int KEEP_EXTRA = 64;

    /**
     * Uma vez por dia: com o depósito cheio (ou quase), joga fora a sobra de matéria-prima coletada ou
     * minerada (pedregulho de 9 pilhas, terra...), guardando o que as obras pedem mais {@link #KEEP_EXTRA}.
     * Comida, sementes e o que foi fabricado não saem. Sem isso o tronco da obra não cabia e a vila parava
     * (teste no pack: acampamento com 576 pedregulhos e 27/27 pilhas).
     */
    public int makeRoom(Settlement s, long now) {
        var inv = s.stockpile();
        // Galho guardado de antes vira tronco (junta com a pilha do tronco).
        for (Key k : new ArrayList<>(inv.items())) {
            Key to = aliases.get(k);
            if (to == null) continue;
            int n = stockOut(s, k, inv.count(k), StockReason.CRAFTED, now);
            int in = stockIn(s, to, n, StockReason.CRAFTED, now);
            if (in < n) stockIn(s, k, n - in, StockReason.RETURNED, now);
        }
        if (inv.usedSlots() < inv.slots() - 2) return 0;
        Map<Key, Integer> keep = new HashMap<>(demandOf(s));
        int freed = 0;
        List<Key> items = new ArrayList<>(inv.items());
        items.sort(Comparator.comparingInt((Key k) -> -inv.count(k)).thenComparing(Key::toString));
        for (Key k : items) {
            GatherDef g = gatherables.stream().filter(x -> x.item().equals(k)).findFirst().orElse(null);
            if (g == null) continue;
            int over = inv.count(k) - keep.getOrDefault(k, 0) - Math.max(KEEP_EXTRA, g.stockTarget());
            if (over <= 0) continue;
            freed += stockOut(s, k, over, StockReason.DISCARDED, now);
        }
        // Ainda cheio de pilhas pequenas e a obra pede um material que nem tem lugar: joga fora pilhas inteiras do que
        // ninguém pede (terra, areia, troncos de outra madeira...), das menores para as maiores, até a coleta voltar.
        boolean needsSlot = keep.entrySet().stream().anyMatch(e -> e.getValue() > 0 && inv.count(e.getKey()) == 0);
        if (needsSlot && inv.slots() - inv.usedSlots() <= MIN_FREE_SLOTS) {
            List<Key> small = new ArrayList<>(inv.items());
            small.sort(Comparator.comparingInt((Key k) -> inv.count(k)).thenComparing(Key::toString));
            for (Key k : small) {
                if (inv.slots() - inv.usedSlots() > MIN_FREE_SLOTS) break;
                if (keep.getOrDefault(k, 0) > 0) continue;
                GatherDef g = gatherables.stream().filter(x -> x.item().equals(k)).findFirst().orElse(null);
                boolean branch = k.path().endsWith("_branch");
                if ((g == null || g.food()) && !branch) continue;
                freed += stockOut(s, k, inv.count(k), StockReason.DISCARDED, now);
            }
        }
        return freed;
    }

    /** Pilhas livres que a coleta precisa (as últimas ficam para colheita e abate) mais uma para o material novo. */
    public static final int MIN_FREE_SLOTS = 5;

    /** Dias sem avançar (nem receber material) antes de uma obra usável ir para o fim da fila. */
    public static final int PARK_AFTER_DAYS = 2;

    /**
     * Uma vez por dia. Uma obra que já serve (paredes, piso, telhado, portas, camas) e está parada há
     * {@link #PARK_AFTER_DAYS} dias esperando material vai para o fim da fila: a vila começa a próxima e volta a
     * ela quando não houver outra (vilarejo de teste 6: o armeiro esperou 2 barras de ferro e a Vila parou de crescer).
     * Quando o material aparece no estoque, ela volta para a frente.
     */
    public void parkStalled(Settlement s, long now) {
        for (var b : s.buildings()) {
            if (b.stage() == dev.aetherfall.lwe.sim.build.Building.Stage.DONE) continue;
            long sig = b.done() * 100_003L + b.delivered().values().stream().mapToLong(Integer::longValue).sum();
            // Relógio voltou para trás (mundo trocado, teste): recomeça a contagem em vez de esperar para sempre.
            if (b.progressSig() != sig || b.progressSince() > now) b.progress(sig, now);
            if (b.parked()) {
                SettlementEconomy econ = economyOf(s);
                boolean ready = blueprints.expand(new LinkedHashMap<>(b.remaining()), k -> s.stockpile().count(k), econ::isRaw, here(s))
                        .entrySet().stream().noneMatch(e -> econ.isRaw(e.getKey()) && e.getValue() > 0);
                if (ready) b.parked(false);
                continue;
            }
            var plan = blueprints.plan(b.plan()).orElse(null);
            if (plan == null) continue;
            boolean stalled = now - b.progressSince() >= PARK_AFTER_DAYS * SimTime.TICKS_PER_DAY;
            if (stalled && rewoodIfStuck(s, b, plan)) { b.resetProgress(); continue; }
            if (!plan.usable(b)) continue;
            if (stalled) b.parked(true);
        }
    }

    /**
     * Obra parada esperando tronco que não existe na região nem no estoque (a madeira dela acabou): o resto da obra
     * passa para a madeira que a vila tiver, guardada ou em volta. Pode acontecer mais de uma vez: a casa sai com as
     * madeiras que houver (pedido do dono, 2026-12-14: "eles podem usar o que tiver"). Teste no pack: a casa do
     * Ninho de Lama ficou dias esperando 5 troncos de carvalho descascado numa taiga sem carvalho.
     */
    public boolean rewoodIfStuck(Settlement s, dev.aetherfall.lwe.sim.build.Building b, dev.aetherfall.lwe.sim.build.BuildingPlan plan) {
        if (plan.def().asIs() || plan.def().wood().isPresent()) return false;
        Key cur = b.wood().orElse(OAK_LOG);
        SettlementEconomy econ = economyOf(s);
        var region = here(s);
        var need = blueprints.expand(new LinkedHashMap<>(b.remaining()), k -> s.stockpile().count(k), econ::isRaw, region);
        // Madeira que trava a obra: não existe na região, ou a região dá tão pouco que levaria mais de SCARCE_DAYS dias
        // (teste no pack, 2026-12-17: casa taiga pedindo 54 troncos de abeto numa mata que dá 1 abeto por dia).
        List<Key> scarce = new ArrayList<>();
        for (Key w : woodChoices()) {
            int missing = need.getOrDefault(w, 0) - s.stockpile().count(w);
            if (missing <= 0) continue;
            if (!region.test(w) || ((dev.aetherfall.lwe.sim.build.Blueprints.Abundance) region).amount(w) * SCARCE_DAYS < missing) scarce.add(w);
        }
        if (scarce.isEmpty()) return false;
        Key target = null;
        int best = 0;
        for (Key w : woodChoices()) {
            if (scarce.contains(w)) continue;
            int n = woodAmount(s, w);
            if (n > best) { best = n; target = w; }
        }
        if (target == null) return false;
        // Cada madeira escassa: da peça dela para a de carvalho, e do carvalho para a madeira nova.
        Map<Key, Key> fwd = target.equals(OAK_LOG) ? Map.of() : blueprints.palette(target);
        Map<Key, Key> map = new HashMap<>();
        for (Key w : scarce) {
            Map<Key, Key> back = new HashMap<>();
            if (!w.equals(OAK_LOG)) blueprints.palette(w).forEach((oak, x) -> back.put(x, oak));
            for (Key k : b.remaining().keySet()) {
                Key oak;
                if (w.equals(OAK_LOG)) {
                    if (!fwd.containsKey(k) && !k.equals(OAK_LOG)) continue; // só as peças de carvalho
                    oak = k;
                } else {
                    if (!back.containsKey(k)) continue;              // só as peças desta madeira
                    oak = back.get(k);
                }
                Key to = fwd.getOrDefault(oak, oak);
                if (!to.equals(k)) map.put(k, to);
            }
        }
        if (map.isEmpty()) return false;
        Optional<Key> wood = scarce.contains(cur) ? (target.equals(OAK_LOG) ? Optional.empty() : Optional.of(target)) : b.wood();
        b.rewood(wood, map);
        return true;
    }

    /** Madeira que levaria mais que isso em dias de reposição da região para a obra conta como escassa. */
    static final int SCARCE_DAYS = 6;

    static final Key OAK_LOG = Key.of("minecraft", "oak_log");

    /** Troncos que as plantas sabem usar: o carvalho delas e os da paleta. */
    private List<Key> woodChoices() {
        List<Key> out = new ArrayList<>();
        out.add(OAK_LOG);
        out.addAll(blueprints.woods());
        return out;
    }

    /** Quanto desta madeira a vila tem: guardada no estoque mais a que cresce em volta (perto e longe). */
    private int woodAmount(Settlement s, Key log) {
        int n = s.stockpile().count(log);
        for (GatherDef g : gatherables)
            if (g.item().equals(log) && g.regrowthPerDay() > 0f) n += s.survey().resource(g.id()) + s.survey().far(g.id());
        return n;
    }

    /** Uma vez por dia: se não há obra, escolhe a próxima pela necessidade da aldeia. */
    public Optional<dev.aetherfall.lwe.sim.build.Building> planBuilding(Settlement s, long now, SplittableRandom random) {
        Optional<Key> species = dominantSpecies(s);
        if (species.isEmpty()) return Optional.empty();
        int alive = (int) s.residentList().stream().filter(id -> data.personas.get(id).filter(Persona::alive).isPresent()).count();
        SettlementEconomy econ = economyOf(s);
        var b = dev.aetherfall.lwe.sim.build.SettlementPlanner.next(s, blueprints, alive, species.get(), regionalWood(s),
                plan -> feasible(s, plan, econ), random, now, (ox, oz, w, d, r) -> !badLot(s, ox, oz, w, d), plannerContext(s));
        b.ifPresent(x -> bus.publish(new SimEvents.BuildingPlanned(now, s.id(), x.id(), x.plan())));
        return b;
    }

    /**
     * A madeira mais farta da vila (levantamento perto e longe, mais a guardada no estoque), se não for carvalho e se as
     * construções souberem usá-la. Vazio: carvalho, como nas plantas.
     */
    public Optional<Key> regionalWood(Settlement s) {
        Key best = null;
        int bestN = 0;
        for (GatherDef g : gatherables) {
            if (g.regrowthPerDay() <= 0f) continue; // só madeira tem reposição limitada
            // A que cresce em volta e a que já está guardada: a vila usa o que tiver.
            int n = s.survey().resource(g.id()) + s.survey().far(g.id()) + s.stockpile().count(g.item());
            if (n > bestN || (n == bestN && n > 0 && best != null && g.item().toString().compareTo(best.toString()) < 0)) {
                best = g.item();
                bestN = n;
            }
        }
        if (best == null || !blueprints.woods().contains(best)) return Optional.empty();
        return Optional.of(best);
    }

    /**
     * O terreno do lote não serve (árvores, água, obra de jogador, morro): tenta outro lote que o lado
     * do jogo aprove. Sem lote bom, a obra fica parada com o motivo.
     */
    public boolean relocate(Settlement s, dev.aetherfall.lwe.sim.build.Building b,
                            dev.aetherfall.lwe.sim.build.SettlementPlanner.LotCheck check, String why) {
        return relocate(s, b, check, why, -1);
    }

    /**
     * Como {@link #relocate(Settlement, dev.aetherfall.lwe.sim.build.Building,
     * dev.aetherfall.lwe.sim.build.SettlementPlanner.LotCheck, String)}; sem lote bom e sem bloco no mundo,
     * a obra é desfeita: o material entregue volta ao estoque e o lote fica marcado como ruim, para a vila
     * escolher outra obra ou outro lugar no dia seguinte (teste no pack, 2026-12-14: obras paradas para sempre
     * por árvore ou morro no lote).
     */
    public boolean relocate(Settlement s, dev.aetherfall.lwe.sim.build.Building b,
                            dev.aetherfall.lwe.sim.build.SettlementPlanner.LotCheck check, String why, long now) {
        var plan = blueprints.plan(b.plan()).orElse(null);
        if (plan == null) return false;
        List<int[]> bad = badLots.computeIfAbsent(s.id(), k -> new ArrayList<>());
        bad.add(new int[] {b.x(), b.z(), b.sizeX(), b.sizeZ()});
        SplittableRandom random = new SplittableRandom(b.id().getLeastSignificantBits() ^ b.x() * 31L ^ b.z());
        boolean moved = dev.aetherfall.lwe.sim.build.SettlementPlanner.relocate(s, b, plan, random, (ox, oz, w, d, r) -> {
            if (badLot(s, ox, oz, w, d)) return false;
            boolean ok = check.ok(ox, oz, w, d, r);
            if (!ok) bad.add(new int[] {ox, oz, w, d});
            return ok;
        });
        if (moved) return true;
        if (b.placed() == 0 && now >= 0) {
            b.delivered().forEach((k, n) -> { if (n > 0) stockIn(s, k, n, StockReason.RETURNED, now); });
            s.buildings().remove(b);
            return false;
        }
        b.block(why + " e nenhum outro lote livre serve");
        return false;
    }

    /** Lotes que o lado do jogo já recusou (árvore, morro, água), por vila. Só em memória: o terreno muda. */
    private final Map<UUID, List<int[]>> badLots = new HashMap<>();

    /** O lote cobre um lugar que o mundo já recusou? */
    public boolean badLot(Settlement s, int ox, int oz, int w, int d) {
        for (int[] l : badLots.getOrDefault(s.id(), List.of()))
            if (ox < l[0] + l[2] && l[0] < ox + w && oz < l[1] + l[3] && l[1] < oz + d) return true;
        return false;
    }

    /** Os materiais brutos da construção existem na região (ou já estão guardados)? */
    boolean feasible(Settlement s, dev.aetherfall.lwe.sim.build.BuildingPlan plan, SettlementEconomy econ) {
        return missing(s, plan, econ).isEmpty();
    }

    /** Matéria-prima que dá para coletar na região deste assentamento (pelo levantamento). */
    java.util.function.Predicate<Key> here(Settlement s) {
        return new dev.aetherfall.lwe.sim.build.Blueprints.Abundance() {
            private final Map<Key, Boolean> has = new HashMap<>();
            private final Map<Key, Double> much = new HashMap<>();
            @Override public boolean test(Key k) {
                return has.computeIfAbsent(k, x -> gatherables.stream().anyMatch(g -> g.item().equals(x) && g.availability(s.survey()) > 0f));
            }
            /** Quanto por dia: a cota diária (madeira) ou, sem cota, a disponibilidade vezes a coleta por hora. */
            @Override public double amount(Key k) {
                return much.computeIfAbsent(k, this::compute);
            }
            private double compute(Key k) {
                double most = 0;
                for (GatherDef g : gatherables) {
                    if (!g.item().equals(k)) continue;
                    float av = g.availability(s.survey());
                    if (av <= 0f) continue;
                    int q = g.dailyQuota(s.survey());
                    most = Math.max(most, q == Integer.MAX_VALUE ? av * g.perWorkerHour() * 24 : q);
                }
                return most;
            }
        };
    }

    /** O primeiro material que impede a obra (e por quê), ou vazio se ela cabe na região. */
    Optional<String> missing(Settlement s, dev.aetherfall.lwe.sim.build.BuildingPlan plan, SettlementEconomy econ) {
        Map<Key, Integer> all = blueprints.expand(plan.materials(), k -> s.stockpile().count(k), econ::isRaw, here(s));
        for (Key k : all.keySet()) {
            if (!econ.isRaw(k)) {
                if (blueprints.recipeFor(k).isEmpty()) return Optional.of(k + " (sem receita)");
                continue;
            }
            // Material que só chega por comércio (osso, corante): só com o suficiente já guardado.
            if (trade.traded(k) && gatherables.stream().noneMatch(x -> x.item().equals(k))) {
                if (s.stockpile().count(k) < all.get(k)) return Optional.of(k + " (espera o comerciante)");
                continue;
            }
            if (s.stockpile().count(k) > 0) continue;
            GatherDef g = gatherables.stream().filter(x -> x.item().equals(k)).findFirst().orElse(null);
            if (g != null && g.availability(s.survey()) <= 0f) return Optional.of(k + " (não há na região)");
        }
        return Optional.empty();
    }

    /**
     * Camas e casas de vila antiga adotada e o rumo do líder, para o planejador de obras. Sem líder vivo, a ordem de
     * sempre (o rumo só muda a fila quando alguém decide).
     */
    private dev.aetherfall.lwe.sim.build.SettlementPlanner.Context plannerContext(Settlement s) {
        var adopted = life.book().adoptedOf(s.id());
        Optional<dev.aetherfall.lwe.sim.leader.Agenda> agenda = leaders().leaderOf(s).isPresent()
                ? Optional.of(leaders().agendaOf(s)) : Optional.empty();
        return new dev.aetherfall.lwe.sim.build.SettlementPlanner.Context(adopted.map(a -> a.beds()).orElse(0),
                adopted.map(a -> a.houses()).orElse(0), agenda);
    }

    /**
     * Para o comando de informação: o que a vila quer construir agora e, se não começa, por quê.
     */
    public String nextBuildingStatus(Settlement s) {
        var active = s.activeBuilding().filter(b -> !b.parked());
        if (active.isPresent()) return "em obra: " + active.get().plan();
        Optional<Key> species = dominantSpecies(s);
        if (species.isEmpty()) return "ninguém vivo";
        int alive = (int) s.residentList().stream().filter(id -> data.personas.get(id).filter(Persona::alive).isPresent()).count();
        var need = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, blueprints, alive, species.get(), plannerContext(s));
        if (need.isEmpty()) return "nada a construir";
        var f = need.get().function();
        SettlementEconomy econ = economyOf(s);
        List<String> why = new ArrayList<>();
        int ok = 0;
        for (var p : blueprints.plans()) {
            if (p.def().function() != f || !p.def().builtBy(species.get())) continue;
            String r;
            if (!p.buildable()) r = "falta bloco no pack";
            else if (!p.def().allowedAt(s.tier())) r = "nível";
            else if (f == dev.aetherfall.lwe.sim.build.BuildingFunction.HOUSING && p.beds() == 0) r = "sem cama";
            else {
                var local = blueprints.withWood(p, regionalWood(s));
                Optional<String> m = missing(s, local, econ);
                Optional<String> oak = m.isPresent() && local != p ? missing(s, p, econ) : m;
                if (m.isEmpty() || oak.isEmpty()) { ok++; continue; }
                r = local != p ? "com a madeira da região: " + m.get() + " / de carvalho: " + oak.get() : m.get();
            }
            why.add(p.id().path() + ": " + r);
        }
        return f.name().toLowerCase(java.util.Locale.ROOT) + " (" + need.get().why() + ") · " + ok + " opções possíveis"
                + (ok > 0 ? " (se não começa, é o lote: veja o log 'lote ruim')" : "")
                + (why.isEmpty() ? "" : " · " + String.join("; ", why));
    }

    /** Efeitos das construções prontas: estações de trabalho e espaço de armazenamento. */
    void applyBuildings(Settlement s) {
        int storage = 0;
        for (var b : s.buildings()) {
            if (b.stage() != dev.aetherfall.lwe.sim.build.Building.Stage.DONE) continue;
            var plan = blueprints.plan(b.plan()).orElse(null);
            if (plan == null) continue;
            plan.stations().forEach(st -> s.farm().addStation(st));
            storage += plan.storage();
        }
        int slots = Settlement.DEFAULT_STOCKPILE_SLOTS + storage / 27 * 27;
        if (s.stockpile().slots() < slots) s.stockpile().setSlots(slots);
    }

    /** Camas das moradias que já dão para morar (paredes, piso, telhado, portas e camas prontos). */
    public int beds(Settlement s) {
        int beds = 0;
        for (var b : s.buildings()) {
            var plan = blueprints.plan(b.plan()).orElse(null);
            if (plan != null && plan.usable(b) && plan.def().function() == dev.aetherfall.lwe.sim.build.BuildingFunction.HOUSING) beds += plan.beds();
        }
        return beds;
    }

    /** Materiais que a aldeia precisa além do estoque normal (obras em andamento). */
    public Map<Key, Integer> demandOf(Settlement s) {
        SettlementEconomy econ = economyOf(s);
        // A reserva do nível também é aberta em receitas: flechas viram pedra-de-fogo, graveto e pena (item 3.7);
        // assim os coletores buscam o que falta e os artesãos fabricam as flechas.
        Map<Key, Integer> reserve = new LinkedHashMap<>(villages.suppliesFor(s));
        dev.aetherfall.lwe.sim.economy.PortReserve.of(s).forEach((k, v) -> reserve.merge(k, v, Integer::sum)); // naves
        Map<Key, Integer> supplies = reserve.isEmpty() ? new LinkedHashMap<>()
                : blueprints.expand(reserve, k -> dev.aetherfall.lwe.sim.economy.PortReserve.have(s, k), econ::isRaw, here(s));
        // O muro em obra pede troncos ou pedra.
        walls.demand(s).forEach((k, v) -> supplies.merge(k, v, Integer::sum));
        // Obra começada e parada esperando material (ex.: a casa a 2 blocos do fim esperando o baú) continua pedindo o
        // que falta: senão ninguém fabrica o baú e a casa nunca fica pronta (teste no pack, 2026-12-17, Vau das Pedras).
        Map<Key, Integer> parkedNeed = new LinkedHashMap<>();
        for (var b : s.buildings())
            if (b.parked() && b.done() > 0 && b.stage() != dev.aetherfall.lwe.sim.build.Building.Stage.DONE)
                b.remaining().forEach((k, v) -> parkedNeed.merge(k, v, Integer::sum));
        if (!parkedNeed.isEmpty())
            blueprints.expand(parkedNeed, k -> s.stockpile().count(k), econ::isRaw, here(s)).forEach((k, v) -> supplies.merge(k, v, Integer::sum));
        var active = s.activeBuilding().orElse(null);
        if (active == null) return supplies;
        Map<Key, Integer> need = new LinkedHashMap<>(active.remaining());
        Map<Key, Integer> out = new LinkedHashMap<>(blueprints.expand(need, k -> s.stockpile().count(k), econ::isRaw, here(s)));
        // Estações que faltam para alguma receita da cadeia (ex.: fornalha para o vidro) também viram pedido.
        Map<Key, Integer> stations = new LinkedHashMap<>();
        for (Key k : out.keySet()) {
            blueprints.recipeFor(k).map(r -> r.station())
                    .filter(st -> !st.namespace().equals("livingworld") && !s.farm().stations().contains(st))
                    .filter(st -> blueprints.recipeFor(st).isPresent())
                    .ifPresent(st -> stations.put(st, 1));
        }
        if (!stations.isEmpty()) blueprints.expand(stations, k -> s.stockpile().count(k), econ::isRaw, here(s))
                .forEach((k, v) -> out.merge(k, v, Integer::sum));
        // A reserva do nível (flechas, pedra, madeira, ferro) também é pedido.
        supplies.forEach((k, v) -> out.merge(k, v, Integer::sum));
        return out;
    }

    /**
     * Uma vez por dia: se a comida guardada está abaixo da reserva desejada, o assentamento tira
     * gente da coleta, do transporte e do comércio para plantar, criar e cozinhar.
     */
    public int rebalanceJobs(Settlement s) {
        return rebalanceBuilders(s) + rebalanceFood(s) + dev.aetherfall.lwe.sim.economy.FisherJobs.rebalance(this, s);
    }

    /** Com obra em andamento e ninguém construindo, 15% dos coletores e carregadores viram construtores. */
    int rebalanceBuilders(Settlement s) {
        if (s.activeBuilding().isEmpty()) return 0;
        List<Persona> people = new ArrayList<>();
        for (UUID id : s.residentList()) data.personas.get(id).filter(Persona::alive).ifPresent(people::add);
        long builders = people.stream().filter(p -> professionOf(p).map(d -> d.work() == WorkKind.BUILD).orElse(false)).count();
        int want = (int) Math.ceil(people.size() * 0.15);
        int moved = 0;
        for (WorkKind from : List.of(WorkKind.GATHER, WorkKind.HAUL, WorkKind.TRADE)) {
            for (Persona p : people) {
                if (builders >= want) return moved;
                ProfessionDef cur = professionOf(p).orElse(null);
                if (cur != null && (cur.work() != from || cur.armed())) continue;
                Optional<Key> target = defs.species(p.species()).flatMap(sp -> sp.professions().stream()
                        .filter(k -> defs.profession(k).map(d -> d.work() == WorkKind.BUILD).orElse(false)).findFirst());
                if (target.isPresent() && assignProfession(p, target.get())) {
                    builders++;
                    moved++;
                }
            }
        }
        return moved;
    }

    int rebalanceFood(Settlement s) {
        float reserve = reserveDays(s);
        List<Persona> people = new ArrayList<>();
        for (UUID id : s.residentList()) data.personas.get(id).filter(Persona::alive).ifPresent(people::add);
        int n = people.size();
        if (reserve >= 2f * economyConfig.reserveDays()) return releaseFoodWorkers(people);
        if (reserve >= economyConfig.reserveDays()) return 0;
        Map<WorkKind, Integer> want = new EnumMap<>(WorkKind.class);
        // Vila pequena foca em crescer: só vira lavrador quem precisa; cozinheiro e criador extra só numa fome
        // de verdade (o que cozinha e cria hoje já ajuda na obra metade do tempo, ver workNow).
        boolean small = small(s);
        boolean hungry = reserve < economyConfig.reserveDays() / 2f;
        want.put(WorkKind.FARM, (int) Math.ceil(n * (small && !hungry ? 0.25 : 0.30)));
        if (!small || hungry) {
            want.put(WorkKind.HERD, (int) Math.ceil(n * 0.10));
            want.put(WorkKind.COOK, (int) Math.ceil(n / 10.0));
        }
        // Quem cede gente: primeiro transporte, comércio e oficina; coleta e obra por último. Fora de uma fome
        // de verdade (menos de meia reserva), a aldeia não fica sem coletor nem sem construtor: sem eles ninguém
        // traz madeira e pedra e nada mais se constrói.
        List<WorkKind> donors = List.of(WorkKind.HAUL, WorkKind.TRADE, WorkKind.CRAFT, WorkKind.GATHER, WorkKind.BUILD);
        boolean severe = reserve < economyConfig.reserveDays() / 2f;
        Map<WorkKind, Integer> keepAtLeast = new EnumMap<>(WorkKind.class);
        keepAtLeast.put(WorkKind.GATHER, severe ? 1 : 2);
        keepAtLeast.put(WorkKind.BUILD, severe ? 0 : 1);
        Map<WorkKind, Integer> count = new EnumMap<>(WorkKind.class);
        for (Persona p : people) professionOf(p).ifPresent(d -> count.merge(d.work(), 1, Integer::sum));
        int moved = 0;
        for (var goal : want.entrySet()) {
            long have = people.stream().filter(p -> professionOf(p).map(d -> d.work() == goal.getKey()).orElse(false)).count();
            for (WorkKind from : donors) {
                for (Persona p : people) {
                    if (have >= goal.getValue()) break;
                    ProfessionDef cur = professionOf(p).orElse(null);
                    if (cur != null && (cur.work() != from || cur.armed())) continue;
                    if (cur != null && count.getOrDefault(from, 0) <= keepAtLeast.getOrDefault(from, 0)) break;
                    Optional<Key> target = defs.species(p.species()).flatMap(sp -> sp.professions().stream()
                            .filter(k -> defs.profession(k).map(d -> d.work() == goal.getKey()).orElse(false)).findFirst());
                    if (target.isPresent() && assignProfession(p, target.get())) {
                        have++;
                        moved++;
                    }
                }
            }
        }
        return moved;
    }

    /**
     * Com o dobro da reserva guardado, quem sobra na lavoura, nos cercados e na cozinha volta a
     * coletar (madeira, pedra e o resto que a aldeia também precisa). Fica uma equipe mínima para a
     * comida não parar: entre uma e duas vezes a reserva nada muda, para não trocar de ofício todo dia.
     */
    private int releaseFoodWorkers(List<Persona> people) {
        int n = people.size();
        Map<WorkKind, Integer> keep = new EnumMap<>(WorkKind.class);
        keep.put(WorkKind.FARM, (int) Math.ceil(n * 0.15));
        keep.put(WorkKind.HERD, 1);
        keep.put(WorkKind.COOK, 1);
        Map<WorkKind, Integer> seen = new EnumMap<>(WorkKind.class);
        int moved = 0;
        for (Persona p : people) {
            ProfessionDef cur = professionOf(p).orElse(null);
            if (cur == null || !keep.containsKey(cur.work())) continue;
            if (seen.merge(cur.work(), 1, Integer::sum) <= keep.get(cur.work())) continue;
            Optional<Key> gather = defs.species(p.species()).flatMap(sp -> sp.professions().stream()
                    .filter(k -> defs.profession(k).map(d -> d.work() == WorkKind.GATHER).orElse(false)).findFirst());
            if (gather.isPresent() && assignProfession(p, gather.get())) moved++;
        }
        return moved;
    }

    private boolean economySlice(long tick, Budget budget) {
        if (economyCursor == 0) economyRound = new ArrayList<>(data.communities.settlements());
        while (economyCursor < economyRound.size()) {
            if (!budget.hasTime()) return false;
            Settlement s = economyRound.get(economyCursor++);
            long last = lastEconomy.containsKey(s.id()) ? lastEconomy.getLong(s.id()) : tick - 1000;
            // Recupera as horas que faltaram (servidor atrasado), no máximo dois dias de uma vez.
            long from = Math.max(last, tick - 48_000L);
            for (long t = from + 1000; t <= tick; t += 1000) economyHour(s, t);
            lastEconomy.put(s.id(), Math.max(last, from + ((tick - from) / 1000) * 1000));
        }
        economyCursor = 0;
        economyRound = List.of();
        return true;
    }

    private boolean lifeSlice(long tick, Budget budget) {
        if (lifeCursor == 0) lifeRound = new ArrayList<>(data.personas.all());
        while (lifeCursor < lifeRound.size()) {
            if (!budget.hasTime()) return false;
            live(lifeRound.get(lifeCursor++), tick);
        }
        lifeCursor = 0;
        lifeRound = List.of();
        return true;
    }
}
