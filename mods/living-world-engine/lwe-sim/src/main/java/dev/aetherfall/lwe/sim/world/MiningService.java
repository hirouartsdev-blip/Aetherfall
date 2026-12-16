package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.sim.economy.MineSite;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.war.Battle;
import dev.aetherfall.lwe.sim.work.Expedition;
import dev.aetherfall.lwe.sim.work.ExpeditionBook;
import dev.aetherfall.lwe.sim.work.MiningConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Mineração em grupo (pedido do dono do pack): pedra e minério não aparecem mais na coleta comum.
 *
 * <p>Uma vez por dia, uma vila que precisa de pedra, carvão, ferro ou cobre manda 2 ou 3 trabalhadores
 * (coletores primeiro, depois carregadores) até o melhor lugar de mineração achado no levantamento:
 * encosta, paredão ou entrada de caverna, com mais peso para onde se viu minério. Se a vila tem pelo
 * menos 2 lutadores em casa, um deles vai junto de escolta.
 *
 * <p>O grupo minera {@link MiningConfig#workHours()} horas seguidas, de dia ou de noite, e volta. Longe
 * dos jogadores, tudo é em números: o que sai depende do que se viu no lugar, e a cada hora há uma
 * chance de topar com monstros; a luta é resolvida por {@link Battle}, a escolta luta inteira e os
 * trabalhadores pela metade. Quem perde foge e larga metade da carga. Perto de um jogador, os corpos
 * mineram blocos de verdade (o lado do jogo chama {@link #addHaul}) e os monstros são os de verdade.
 */
public final class MiningService {
    /** Ferimento de quem foge da mina sem escolta (fração da vida). */
    static final float FLEE_HIT_MIN = 0.1f, FLEE_HIT_MAX = 0.35f;
    private final WorldSim sim;
    private final ExpeditionBook book;
    private MiningConfig config = MiningConfig.DEFAULT;
    private final Map<UUID, Long> councilDay = new HashMap<>();
    private List<Settlement> round = List.of();
    private int cursor;

    MiningService(WorldSim sim, ExpeditionBook book) {
        this.sim = sim;
        this.book = book;
    }

    public MiningConfig config() { return config; }
    public void setConfig(MiningConfig config) { this.config = config; }
    public ExpeditionBook book() { return book; }

    public Optional<Expedition> of(UUID persona) {
        return book.of(persona);
    }

    /** Para onde o grupo está indo agora (a mina, ou a casa na volta). */
    public Optional<Location> objective(Expedition e) {
        if (e.phase() == Expedition.Phase.RETURN) return sim.communities().settlement(e.home()).map(Settlement::center);
        return Optional.of(e.site());
    }

    // ------------------------------------------------------------------ decisão

    boolean councilSlice(long now, Budget budget) {
        if (!config.enabled()) return true;
        if (cursor >= round.size()) {
            round = new ArrayList<>(sim.communities().settlements());
            cursor = 0;
        }
        long day = now / SimTime.TICKS_PER_DAY;
        while (cursor < round.size() && budget.hasTime()) {
            Settlement s = round.get(cursor++);
            if (sim.communities().settlement(s.id()).isEmpty()) continue;
            Long last = councilDay.get(s.id());
            if (last != null && last >= day) continue;
            councilDay.put(s.id(), day);
            plan(s, now);
        }
        return true;
    }

    /** Quanto falta de cada coisa minerada (meta de estoque + o que as obras pedem − o que tem). */
    public Map<Key, Integer> need(Settlement s) {
        Map<Key, Integer> demand = sim.demandOf(s);
        Map<Key, Integer> out = new HashMap<>();
        for (GatherDef g : sim.gatherables()) {
            if (!g.mined()) continue;
            int want = g.stockTarget() + demand.getOrDefault(g.item(), 0) - s.stockpile().count(g.item());
            if (want > 0) out.put(g.id(), want);
        }
        return out;
    }

    /** A obra em andamento pede pedra ou minério que o estoque não tem. */
    public boolean buildingWaitsForMined(Settlement s) {
        if (s.activeBuilding().isEmpty()) return false;
        Map<Key, Integer> demand = sim.demandOf(s);
        for (GatherDef g : sim.gatherables())
            if (g.mined() && demand.getOrDefault(g.item(), 0) > s.stockpile().count(g.item())) return true;
        return false;
    }

    /** A vila decide se manda um grupo minerar hoje. Devolve o grupo, se saiu um. */
    public Optional<Expedition> plan(Settlement home, long now) {
        if (!config.enabled() || book.from(home.id()).isPresent()) return Optional.empty();
        if (need(home).isEmpty()) return Optional.empty();
        Optional<MineSite> site = bestSite(home);
        if (site.isEmpty()) return Optional.empty();
        return send(home, site.get(), now);
    }

    /** Manda um grupo minerar em {@code site} (decisão da vila ou comando de administrador). */
    public Optional<Expedition> send(Settlement home, MineSite site, long now) {
        if (book.from(home.id()).isPresent()) return Optional.empty();
        List<Persona> free = new ArrayList<>();
        for (UUID id : home.residentList()) {
            // Criança não minera; villager nativo (vila antiga adotada) tem o próprio corpo do jogo, que fica na vila.
            sim.personas().get(id).filter(Persona::alive).filter(p -> !sim.isAway(p.id()))
                    .filter(p -> !sim.life().isChild(p, now) && !sim.life().book().isNative(p.id())).ifPresent(free::add);
        }
        List<Persona> workers = new ArrayList<>();
        for (WorkKind kind : List.of(WorkKind.GATHER, WorkKind.HAUL)) {
            for (Persona p : free) {
                if (workers.size() >= config.maxWorkers()) break;
                if (!sim.war().isFighter(p) && work(p) == kind && !workers.contains(p)) workers.add(p);
            }
        }
        // Vila pequena: todo mundo ajuda a erguê-la, então quem tem outro ofício também vai minerar.
        // O construtor fica se há obra, a não ser que a obra esteja esperando justamente pedra ou minério:
        // aí ele vai também (sem ele o grupo nem sai e a obra fica parada para sempre).
        // Ninguém vai se a vila está passando fome.
        if (workers.size() < 2 && sim.small(home) && sim.reserveDays(home) >= 1f) {
            boolean building = home.activeBuilding().isPresent();
            for (Persona p : free) {
                if (workers.size() >= config.maxWorkers()) break;
                if (sim.war().isFighter(p) || workers.contains(p)) continue;
                if (building && work(p) == WorkKind.BUILD) continue;
                workers.add(p);
            }
            if (workers.size() < 2 && building && buildingWaitsForMined(home)) {
                for (Persona p : free) {
                    if (workers.size() >= 2) break;
                    if (sim.war().isFighter(p) || workers.contains(p)) continue;
                    workers.add(p);
                }
            }
        }
        if (workers.size() < 2) return Optional.empty();
        List<Persona> fighters = free.stream().filter(sim.war()::isFighter).toList();
        List<UUID> escorts = fighters.size() >= 2 ? List.of(fighters.get(0).id()) : List.of();
        Expedition e = new Expedition(UUID.randomUUID(), home.id(), workers.stream().map(Persona::id).toList(), escorts,
                site.at(), site.ores(), home.center(), now);
        book.add(e);
        // Levam comida para o turno inteiro: 1 de cada por pessoa.
        for (UUID m : e.members()) {
            Persona p = sim.personas().get(m).orElseThrow();
            Key food = home.stockpile().best(sim.catalog()::nutrition);
            if (food != null && sim.catalog().nutrition(food) > 0 && p.inventory().add(food, 1) == 1) {
                sim.stockOut(home, food, 1, StockReason.WITHDRAWN, now);
            }
        }
        sim.bus().publish(new SimEvents.ExpeditionLeft(now, e.id(), home.id(), e.workers().size(), e.escorts().size()));
        return Optional.of(e);
    }

    private WorkKind work(Persona p) {
        return p.profession().flatMap(sim.definitions()::profession).map(ProfessionDef::work).orElse(WorkKind.HAUL);
    }

    /**
     * O melhor lugar: mais pedra exposta e minério, menos caminhada. Se o levantamento não achou nenhum
     * (região ainda não vista, planície), cavam uma pedreira rasa ao lado da vila: só rocha, sem minério visto.
     */
    /** Minas sem caminho, por vila (só em memória: o terreno muda e o servidor reinicia). */
    private final Map<UUID, java.util.Set<Long>> badSites = new java.util.HashMap<>();

    private static long siteKey(Location l) {
        return Location.chunkKey((int) Math.floor(l.x()) >> 2, (int) Math.floor(l.z()) >> 2);
    }

    /** Fase durando mais que o triplo do tempo de caminhada (mais 2 horas): o grupo não está chegando. */
    boolean lost(Expedition e, Settlement home, long now) {
        double dist = e.site().horizontalDistance(home.center());
        long allowed = (long) (dist / Math.max(1, config.walkPerHour()) * 1000 * 3) + 2000;
        return now - e.since() > allowed;
    }

    public Optional<MineSite> bestSite(Settlement home) {
        var bad = badSites.getOrDefault(home.id(), java.util.Set.of());
        Optional<MineSite> best = home.survey().mines().stream()
                .filter(m -> !bad.contains(siteKey(m.at())))
                .filter(m -> m.at().horizontalDistance(home.center()) <= config.maxDistance())
                // Subir ou descer muito custa como andar: um paredão 20 blocos acima da praça vale menos que uma
                // encosta na mesma altura.
                .max(Comparator.comparingDouble(m -> m.score() / (1 + m.at().horizontalDistance(home.center()) / 64
                        + Math.abs(m.at().y() - home.center().y()) / 8)));
        if (best.isPresent()) return best;
        Location c = home.center();
        double r = Math.max(16, home.radius() + 8);
        return Optional.of(new MineSite(new Location(c.dimension(), c.x() + r, c.y(), c.z()), 0, Map.of()));
    }

    // ------------------------------------------------------------------ grupos fora de casa

    boolean slice(long now, Budget budget) {
        for (Expedition e : book.all()) {
            if (!budget.hasTime()) return false;
            step(e, now);
        }
        return true;
    }

    /** Avança todos os grupos até {@code now} (testes e comandos). */
    public void advance(long now) {
        for (Expedition e : book.all()) step(e, now);
    }

    void step(Expedition e, long now) {
        for (UUID id : e.members()) if (sim.personas().get(id).filter(Persona::alive).isEmpty()) book.dropMember(e, id);
        List<Persona> alive = members(e);
        Optional<Settlement> home = sim.communities().settlement(e.home());
        if (alive.isEmpty() || home.isEmpty()) {
            finish(e, now, alive.isEmpty() ? "ninguém voltou" : "a casa não existe mais");
            return;
        }
        boolean bodies = alive.stream().anyMatch(p -> sim.isEmbodied(p.id()));
        switch (e.phase()) {
            case GO -> {
                if (lost(e, home.get(), now)) {
                    // O caminho até a mina não existe (penhasco, lago): desiste dela e volta; a vila escolhe outra depois.
                    // Na rodada de 7 dias no pack, um grupo preso na saída segurou o construtor e o coletor a semana toda.
                    badSites.computeIfAbsent(e.home(), k -> new java.util.HashSet<>()).add(siteKey(e.site()));
                    e.setPhase(Expedition.Phase.RETURN, now);
                    sim.bus().publish(new SimEvents.ExpeditionEnded(now, e.id(), e.home(), "sem caminho até a mina"));
                    break;
                }
                move(e, alive, e.site(), bodies, now);
                if (e.position().horizontalDistance(e.site()) <= 6) e.setPhase(Expedition.Phase.WORK, now);
            }
            case WORK -> {
                float hours = Math.min(24f, (now - e.moved()) / 1000f);
                if (hours <= 0) break;
                e.setPosition(e.position(), now);
                if (!bodies) mineAbstract(e, alive, home.get(), hours, now);
                e.addWorked(hours);
                if (e.worked() >= config.workHours() || e.carried() >= capacity(e)) e.setPhase(Expedition.Phase.RETURN, now);
            }
            case RETURN -> {
                Settlement h = home.get();
                move(e, alive, h.center(), bodies, now);
                // Volta demorando demais (caminho ruim): o grupo se desfaz e cada um volta para casa pela rotina normal.
                if (e.position().horizontalDistance(h.center()) <= Math.max(8, h.radius() * 0.3) || lost(e, h, now)) {
                    for (Map.Entry<Key, Integer> it : e.haul().entrySet()) {
                        sim.stockIn(h, itemOf(it.getKey()), it.getValue(), StockReason.GATHERED, now);
                    }
                    finish(e, now, "voltou com " + e.carried() + " itens " + e.haul());
                }
            }
        }
    }

    private int capacity(Expedition e) {
        return Math.max(1, e.workers().size()) * config.carryPerWorker();
    }

    private Key itemOf(Key gatherId) {
        return sim.gatherables().stream().filter(g -> g.id().equals(gatherId)).map(GatherDef::item).findFirst().orElse(gatherId);
    }

    /** O corpo de um trabalhador tirou {@code n} blocos de verdade de {@code gatherId} (pedra, carvão...). */
    public void addHaul(Expedition e, Key gatherId, int n) {
        if (e.carried() < capacity(e)) e.addHaul(gatherId, Math.min(n, capacity(e) - e.carried()));
    }

    private void mineAbstract(Expedition e, List<Persona> alive, Settlement home, float hours, long now) {
        Random random = new Random(sim.data().seed() ^ e.id().getLeastSignificantBits() ^ now);
        // O que já está na carga conta como resolvido.
        Map<Key, Integer> need = need(home);
        for (Map.Entry<Key, Integer> h : e.haul().entrySet()) need.computeIfPresent(h.getKey(), (k, v) -> Math.max(0, v - h.getValue()));
        int workers = (int) alive.stream().filter(p -> e.workers().contains(p.id())).count();
        float workerHours = workers * hours;
        // O passo pode ser uma fração de hora (o servidor confere os grupos a cada 200 ticks): a parte
        // quebrada vira chance, para o total por hora não depender de quantas vezes se confere.
        int turns = (int) workerHours + (random.nextFloat() < workerHours - (int) workerHours ? 1 : 0);
        // Cada hora de trabalhador vai para o que mais falta, pesando o que existe no lugar.
        for (int h = 0; h < turns && e.carried() < capacity(e); h++) {
            GatherDef best = null;
            float bestScore = 0;
            for (GatherDef g : sim.gatherables()) {
                if (!g.mined()) continue;
                float avail = availability(e, g);
                float want = need.getOrDefault(g.id(), 0) + 1f;   // mesmo sem falta, pedra sempre sai
                float score = avail * want;
                if (score > bestScore) { bestScore = score; best = g; }
            }
            if (best == null) break;
            float amount = best.perWorkerHour() * availability(e, best);
            int n = (int) amount + (random.nextFloat() < amount - (int) amount ? 1 : 0);
            addHaul(e, best.id(), n);
            need.computeIfPresent(best.id(), (k, v) -> Math.max(0, v - n));
        }
        // Monstros dentro da mina: chance por hora, proporcional ao pedaço de hora deste passo.
        float chance = 1f - (float) Math.pow(1f - config.dangerPerHour(), hours);
        for (int h = 0; h < 1; h++) {
            if (random.nextFloat() >= chance) continue;
            if (!skirmish(e, alive, random, now)) {
                e.dropHalf();
                e.setPhase(Expedition.Phase.RETURN, now);
                sim.bus().publish(new SimEvents.ExpeditionAmbushed(now, e.id(), e.home(), false));
                return;
            }
            sim.bus().publish(new SimEvents.ExpeditionAmbushed(now, e.id(), e.home(), true));
            alive = members(e);
            if (alive.isEmpty()) return;
        }
    }

    /**
     * Rocha comum (sem blocos próprios no levantamento) sai em qualquer lugar; minério, conforme o que
     * se viu ali, mais um pouco achado cavando.
     */
    static float availability(Expedition e, GatherDef g) {
        if (g.blocks().isEmpty()) return 1f;
        return Math.min(1f, 0.15f + e.ores().getOrDefault(g.id(), 0) / 4f);
    }

    /** Luta contra 1 a 3 monstros. Devolve se o grupo ficou com o campo. */
    private boolean skirmish(Expedition e, List<Persona> alive, Random random, long now) {
        // Quem cava não enfrenta monstro: corre para fora da mina enquanto a escolta (se houver) segura
        // os monstros. Se a escolta vence, ninguém mais se fere; se cai (ou não havia escolta), os
        // trabalhadores levam um ou dois golpes na fuga, e só morre quem já estava muito ferido.
        List<Persona> escorts = alive.stream().filter(p -> e.escorts().contains(p.id())).toList();
        boolean held = false;
        if (!escorts.isEmpty()) {
            List<Battle.Fighter> party = new ArrayList<>();
            for (Persona p : escorts) {
                Battle.Fighter f = sim.war().fighter(p);
                party.add(new Battle.Fighter(p.id(), f.power(), f.toughness(), p.health()));
            }
            List<Battle.Fighter> monsters = new ArrayList<>();
            int n = 1 + random.nextInt(3);
            for (int i = 0; i < n; i++) monsters.add(new Battle.Fighter(UUID.randomUUID(), 1f, 1f, 1f));
            Battle.Result r = Battle.resolve(monsters, party, 0.3f, random);
            for (Persona p : escorts) {
                float hp = r.health().getOrDefault(p.id(), p.health());
                if (hp <= 0f) {
                    sim.killPersona(p, now);
                    book.dropMember(e, p.id());
                } else {
                    p.setHealth(hp);
                }
            }
            held = r.winner() == Battle.Winner.DEFENDERS;
        }
        if (held) return true;
        for (Persona p : alive) {
            if (e.escorts().contains(p.id()) || !p.alive()) continue;
            float hp = p.health() - (FLEE_HIT_MIN + random.nextFloat() * (FLEE_HIT_MAX - FLEE_HIT_MIN));
            if (hp <= 0f) {
                sim.killPersona(p, now);
                book.dropMember(e, p.id());
            } else {
                p.setHealth(hp);
            }
        }
        return false;
    }

    private void move(Expedition e, List<Persona> alive, Location dest, boolean bodies, long now) {
        if (bodies) {
            double x = 0, y = 0, z = 0;
            int n = 0;
            for (Persona p : alive) {
                if (!sim.isEmbodied(p.id())) continue;
                x += p.location().x(); y += p.location().y(); z += p.location().z();
                n++;
            }
            Location here = new Location(e.position().dimension(), x / n, y / n, z / n);
            e.setPosition(here, now);
            for (Persona p : alive) if (!sim.isEmbodied(p.id())) sim.movePersona(p, here);
            return;
        }
        float hours = Math.min(24f, (now - e.moved()) / 1000f);
        if (hours <= 0) return;
        Location from = e.position();
        double dist = from.horizontalDistance(dest);
        double f = dist <= 0 ? 1 : Math.min(dist, config.walkPerHour() * hours) / dist;
        Location next = new Location(from.dimension(), from.x() + (dest.x() - from.x()) * f,
                from.y() + (dest.y() - from.y()) * f, from.z() + (dest.z() - from.z()) * f);
        e.setPosition(next, now);
        for (Persona p : alive) sim.movePersona(p, next);
    }

    private List<Persona> members(Expedition e) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : e.members()) sim.personas().get(id).filter(Persona::alive).ifPresent(out::add);
        return out;
    }

    private void finish(Expedition e, long now, String why) {
        book.remove(e);
        sim.bus().publish(new SimEvents.ExpeditionEnded(now, e.id(), e.home(), why));
    }
}
