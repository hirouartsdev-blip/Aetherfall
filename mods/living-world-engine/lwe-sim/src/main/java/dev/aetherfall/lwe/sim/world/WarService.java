package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.war.Battle;
import dev.aetherfall.lwe.sim.war.WarBook;
import dev.aetherfall.lwe.sim.war.WarConfig;
import dev.aetherfall.lwe.sim.war.Warband;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Guerra em terra entre assentamentos (G1).
 *
 * <p><b>Decisão.</b> Uma vez por dia, cada assentamento com facção pensa em atacar. Só ataca
 * vizinhos de civilizações hostis que conhece (até {@link WarConfig#scoutRange()}), e só se tiver
 * comida sobrando, lutadores além da guarnição que fica em casa e uma vantagem estimada suficiente,
 * maior quanto mais longe for o alvo. A estimativa da defesa inimiga tem erro: às vezes erram a
 * conta. Facções mais militaristas pensam em atacar mais vezes.
 *
 * <p><b>Marcha.</b> Longe dos jogadores, a tropa anda em números ({@link WarConfig#marchPerHour()}
 * blocos por hora) e os membros são levados junto. Perto de um jogador, os corpos andam de verdade
 * e a posição da tropa segue os corpos.
 *
 * <p><b>Batalha.</b> Se, ao chegar, há corpos da tropa ou do alvo no mundo, a luta é de verdade
 * (as entidades se atacam porque as facções são hostis) e esta classe só acompanha: recua quem
 * perdeu força demais. Sem corpos, a batalha é resolvida por {@link Battle}.
 *
 * <p><b>Consequências.</b> Mortos morrem de verdade. Quem estava no alvo lembra do ataque e de
 * quem matou os seus. Vencedores levam saque do estoque do alvo para casa. As duas civilizações
 * entram em guerra.
 */
public final class WarService {
    /** Quanto conta um não-lutador defendendo a própria casa. */
    static final float MILITIA = 0.35f;

    private final WorldSim sim;
    private final WarBook book;
    private WarConfig config = WarConfig.DEFAULT;
    /** Último dia em que cada assentamento pensou em atacar (não precisa ir para o save). */
    private final Map<UUID, Long> councilDay = new HashMap<>();
    /** Força de defesa no início de cada batalha com corpos (por tropa). */
    private final Map<UUID, Float> defenseStart = new HashMap<>();
    /** Quantos atacantes e defensores havia no início de cada batalha com corpos. */
    private final Map<UUID, int[]> rosterStart = new HashMap<>();
    private List<Settlement> councilRound = List.of();
    private int councilCursor;

    WarService(WorldSim sim, WarBook book) {
        this.sim = sim;
        this.book = book;
    }

    public WarConfig config() { return config; }
    public void setConfig(WarConfig config) { this.config = config; }
    public WarBook book() { return book; }

    public Optional<Warband> bandOf(UUID persona) {
        return book.bandOf(persona);
    }

    /** Para onde a tropa está indo agora (alvo na ida e na luta, casa na volta). */
    public Optional<Location> objective(Warband b) {
        UUID dest = b.phase() == Warband.Phase.RETURN ? b.home() : b.target();
        return sim.communities().settlement(dest).map(Settlement::center);
    }

    // ------------------------------------------------------------------ força

    private float combat(Persona p) {
        float species = sim.definitions().species(p.species()).map(SpeciesDef::combat).orElse(1f);
        // Profissão de elite (Campeão Villager) multiplica a força da espécie.
        return species * p.profession().flatMap(sim.definitions()::profession).map(ProfessionDef::combat).orElse(1f)
                * sim.magic().combatBonus(p); // mago: mais forte a cada grau
    }

    private boolean armed(Persona p) {
        return p.profession().flatMap(sim.definitions()::profession).map(ProfessionDef::armed).orElse(false);
    }

    /** Lutador: profissão armada, ou espécie forte o bastante para lutar sem treino (Ogros). */
    public boolean isFighter(Persona p) {
        return p.alive() && (armed(p) || combat(p) >= 2f);
    }

    public Battle.Fighter fighter(Persona p) {
        float c = combat(p);
        return new Battle.Fighter(p.id(), c * (isFighter(p) ? 1f : MILITIA), c, p.health());
    }

    /** Quem está em casa para defender: moradores vivos que não saíram numa tropa. */
    public List<Persona> defenders(Settlement s) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : s.residentList()) {
            sim.personas().get(id).filter(Persona::alive).filter(p -> book.bandOf(p.id()).isEmpty()).ifPresent(out::add);
        }
        return out;
    }

    private List<Persona> members(Warband b) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : b.members()) sim.personas().get(id).filter(Persona::alive).ifPresent(out::add);
        return out;
    }

    private float strengthOf(List<Persona> people) {
        float s = 0;
        for (Persona p : people) s += fighter(p).strength();
        return s;
    }

    private Optional<Key> civOf(Settlement s) {
        return s.faction().flatMap(sim.definitions()::faction).flatMap(FactionDef::civilization);
    }

    public boolean hostile(Settlement a, Settlement b) {
        Optional<Key> ca = civOf(a), cb = civOf(b);
        if (ca.isEmpty() || cb.isEmpty() || ca.get().equals(cb.get())) return false;
        return sim.diplomacy().get(ca.get(), cb.get(), sim.definitions()).status().isHostile();
    }

    // ------------------------------------------------------------------ decisão

    /** Um pedaço da rodada diária de conselhos de guerra. */
    boolean councilSlice(long now, Budget budget) {
        if (!config.enabled()) return true;
        if (councilCursor >= councilRound.size()) {
            councilRound = new ArrayList<>(sim.communities().settlements());
            councilCursor = 0;
        }
        long day = now / SimTime.TICKS_PER_DAY;
        while (councilCursor < councilRound.size() && budget.hasTime()) {
            Settlement s = councilRound.get(councilCursor++);
            if (sim.communities().settlement(s.id()).isEmpty()) continue;
            Long last = councilDay.get(s.id());
            if (last != null && last >= day) continue;
            councilDay.put(s.id(), day);
            council(s, now);
        }
        return true;
    }

    /** O assentamento pensa em atacar alguém hoje. Devolve a tropa, se saiu uma. */
    public Optional<Warband> council(Settlement home, long now) {
        if (!config.enabled() || book.size() >= config.maxBands()) return Optional.empty();
        if (home.faction().isEmpty() || civOf(home).isEmpty()) return Optional.empty();
        if (book.bandFrom(home.id()).isPresent() || book.resting(home.id(), now)) return Optional.empty();
        if (sim.reserveDays(home) < config.minReserveDays()) return Optional.empty();
        FactionValues values = home.faction().flatMap(sim.definitions()::faction).map(FactionDef::values).orElse(FactionValues.DEFAULT);
        Random random = random(home.id(), now);
        // O líder puxa a vontade de guerra para cima (chefe agressivo) ou para baixo (chefe pacífico).
        if (random.nextFloat() > 0.2f + sim.leaders().militarism(home, values.militarism()) * 0.6f) return Optional.empty();

        List<Persona> sendable = sendable(home);
        if (sendable.size() < config.minFighters()) return Optional.empty();
        float force = strengthOf(sendable);

        Settlement best = null;
        float bestScore = 0;
        for (Settlement t : sim.communities().settlements()) {
            if (t.id().equals(home.id()) || !hostile(home, t)) continue;
            double dist = home.center().horizontalDistance(t.center());
            if (dist > config.scoutRange()) continue;
            if (defenders(t).isEmpty()) continue;
            float noise = 0.8f + random.nextFloat() * 0.4f;
            float defense = strengthOf(defenders(t)) * noise;
            float needed = config.attackRatio() * (1f + (float) (dist / config.scoutRange()) * 0.5f);
            float ratio = force / Math.max(0.1f, defense);
            if (ratio < needed) continue;
            // Facções gananciosas preferem alvos com estoque cheio.
            float score = ratio / needed * (1f + values.greed() * Math.min(1f, t.stockpile().usedSlots() / 27f));
            if (score > bestScore) {
                bestScore = score;
                best = t;
            }
        }
        if (best == null) return Optional.empty();
        return Optional.of(launch(home, best, sendable, now));
    }

    /** Lutadores que podem sair: os mais fortes, deixando a guarnição em casa. */
    private List<Persona> sendable(Settlement home) {
        List<Persona> fighters = new ArrayList<>();
        for (Persona p : defenders(home)) if (isFighter(p)) fighters.add(p);
        fighters.sort(Comparator.comparingDouble((Persona p) -> -fighter(p).strength()));
        int keep = (int) Math.ceil(fighters.size() * config.garrisonShare());
        return new ArrayList<>(fighters.subList(0, Math.max(0, fighters.size() - keep)));
    }

    /**
     * Manda uma tropa atacar {@code target} (comando de administrador ou decisão do conselho).
     * Sem lutadores disponíveis, devolve vazio.
     */
    public Optional<Warband> launch(Settlement home, Settlement target, long now) {
        if (home.faction().isEmpty() || home.id().equals(target.id())) return Optional.empty();
        if (book.bandFrom(home.id()).isPresent()) return Optional.empty();
        List<Persona> sendable = sendable(home);
        if (sendable.isEmpty()) return Optional.empty();
        return Optional.of(launch(home, target, sendable, now));
    }

    private Warband launch(Settlement home, Settlement target, List<Persona> members, long now) {
        Warband b = new Warband(UUID.randomUUID(), home.faction().get(), home.id(), target.id(),
                members.stream().map(Persona::id).toList(), home.center(), now, strengthOf(members));
        book.add(b);
        // Ração: cada um leva até 2 comidas do estoque de casa.
        for (Persona p : members) {
            for (int n = 0; n < 2; n++) {
                Key food = home.stockpile().best(sim.catalog()::nutrition);
                if (food == null || sim.catalog().nutrition(food) <= 0) break;
                if (p.inventory().add(food, 1) == 1) sim.stockOut(home, food, 1, StockReason.WITHDRAWN, now);
            }
        }
        declareWar(home, target, now);
        sim.bus().publish(new SimEvents.RaidLaunched(now, b.id(), home.id(), target.id(), members.size()));
        return b;
    }

    private void declareWar(Settlement a, Settlement b, long now) {
        Optional<Key> ca = civOf(a), cb = civOf(b);
        if (ca.isEmpty() || cb.isEmpty() || ca.get().equals(cb.get())) return;
        DiplomacyTable.Relation r = sim.diplomacy().get(ca.get(), cb.get(), sim.definitions());
        if (r.status() == DiplomaticStatus.WAR) return;
        sim.diplomacy().set(ca.get(), cb.get(), DiplomaticStatus.WAR, Math.min(r.score(), -50f), now);
        sim.bus().publish(new SimEvents.WarDeclared(now, ca.get(), cb.get()));
    }

    // ------------------------------------------------------------------ tropas em campo

    /** Acompanha todas as tropas: marcha, batalha e volta. Chamado a cada poucos segundos. */
    boolean bandsSlice(long now, Budget budget) {
        for (Warband b : book.bands()) {
            if (!budget.hasTime()) return false;
            step(b, now);
        }
        return true;
    }

    /** Avança todas as tropas até {@code now} sem limite de tempo (testes e comandos). */
    public void advance(long now) {
        for (Warband b : book.bands()) step(b, now);
    }

    void step(Warband b, long now) {
        for (UUID id : List.copyOf(b.members())) {
            if (sim.personas().get(id).filter(Persona::alive).isEmpty()) book.dropMember(b, id);
        }
        List<Persona> alive = members(b);
        Optional<Settlement> home = sim.communities().settlement(b.home());
        Optional<Settlement> target = sim.communities().settlement(b.target());
        if (alive.isEmpty()) {
            end(b, now, "a tropa inteira morreu");
            return;
        }
        if (home.isEmpty()) {
            end(b, now, "a casa da tropa não existe mais");
            return;
        }
        if (target.isEmpty() && b.phase() != Warband.Phase.RETURN) b.setPhase(Warband.Phase.RETURN, now);

        boolean bodies = false;
        for (Persona p : alive) bodies |= sim.isEmbodied(p.id());

        switch (b.phase()) {
            case MARCH -> {
                Settlement t = target.get();
                move(b, alive, t.center(), bodies, now);
                if (b.position().horizontalDistance(t.center()) <= Math.max(16, t.radius() * 0.5)) arrive(b, t, alive, now);
            }
            case BATTLE -> fight(b, target.get(), alive, bodies, now);
            case RETURN -> {
                Settlement h = home.get();
                move(b, alive, h.center(), bodies, now);
                if (b.position().horizontalDistance(h.center()) <= Math.max(16, h.radius() * 0.5)) {
                    for (Map.Entry<Key, Integer> e : b.loot().entrySet()) {
                        sim.stockIn(h, e.getKey(), e.getValue(), StockReason.LOOT, now);
                    }
                    book.rest(h.id(), now + (long) config.raidCooldownDays() * SimTime.TICKS_PER_DAY);
                    end(b, now, b.won() ? "voltou com saque" : "voltou derrotada");
                }
            }
        }
    }

    /** Anda até {@code dest}. Com corpos no mundo, a tropa segue os corpos; sem, anda em números. */
    private void move(Warband b, List<Persona> alive, Location dest, boolean bodies, long now) {
        if (bodies) {
            // Posição = média dos membros com corpo; quem está sem corpo é trazido para perto deles.
            double x = 0, y = 0, z = 0;
            int n = 0;
            for (Persona p : alive) {
                if (!sim.isEmbodied(p.id())) continue;
                x += p.location().x(); y += p.location().y(); z += p.location().z();
                n++;
            }
            Location here = new Location(b.position().dimension(), x / n, y / n, z / n);
            b.setPosition(here, now);
            for (Persona p : alive) if (!sim.isEmbodied(p.id())) sim.movePersona(p, scatter(here, p.id()));
            return;
        }
        float hours = Math.min(24f, (now - b.moved()) / 1000f);
        if (hours <= 0) return;
        Location from = b.position();
        double dist = from.horizontalDistance(dest);
        double step = Math.min(dist, config.marchPerHour() * hours);
        double f = dist <= 0 ? 1 : step / dist;
        Location next = new Location(from.dimension(), from.x() + (dest.x() - from.x()) * f,
                from.y() + (dest.y() - from.y()) * f, from.z() + (dest.z() - from.z()) * f);
        b.setPosition(next, now);
        for (Persona p : alive) sim.movePersona(p, scatter(next, p.id()));
    }

    /** Ponto de cada membro em volta do centro da tropa (até 4 blocos). */
    private static Location scatter(Location c, UUID id) {
        long h = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
        double a = (h & 0xFFFF) / 65536.0 * Math.PI * 2, r = 1 + ((h >>> 16) & 0xFF) / 255.0 * 3;
        return new Location(c.dimension(), c.x() + Math.cos(a) * r, c.y(), c.z() + Math.sin(a) * r);
    }

    private void arrive(Warband b, Settlement t, List<Persona> alive, long now) {
        List<Persona> def = defenders(t);
        // Quem estava em casa vê o ataque: lembra da facção que atacou.
        Rumor fact = new Rumor(UUID.randomUUID(), Deed.ATTACKED_COMMUNITY, Subject.faction(b.faction()),
                Subject.settlement(t.id()), t.faction(), Optional.of(t.id()), now, Optional.of(t.center()), 1f);
        sim.witness(fact, def, now);
        boolean bodies = false;
        for (Persona p : alive) bodies |= sim.isEmbodied(p.id());
        for (Persona p : def) bodies |= sim.isEmbodied(p.id());
        b.setPhase(Warband.Phase.BATTLE, now);
        if (bodies) {
            defenseStart.put(b.id(), strengthOf(def));
            rosterStart.put(b.id(), new int[]{alive.size(), def.size()});
            sim.bus().publish(new SimEvents.BattleStarted(now, b.id(), t.id(), true));
        } else {
            resolveAbstract(b, t, alive, def, now);
        }
    }

    /** Batalha com corpos: as entidades lutam; aqui só se decide quando alguém desiste. */
    private void fight(Warband b, Settlement t, List<Persona> alive, boolean bodies, long now) {
        List<Persona> def = defenders(t);
        boolean defBodies = false;
        for (Persona p : def) defBodies |= sim.isEmbodied(p.id());
        if (!bodies && !defBodies) {
            // Os jogadores foram embora no meio da luta: o resto é resolvido em números.
            resolveAbstract(b, t, alive, def, now);
            return;
        }
        float sa = strengthOf(alive), sd = strengthOf(def);
        float d0 = defenseStart.computeIfAbsent(b.id(), k -> sd);
        boolean defendersBroke = sd <= 0 || sd < d0 * config.retreatRatio() && sa >= b.startStrength() * config.retreatRatio();
        boolean attackersBroke = sa < b.startStrength() * config.retreatRatio();
        boolean timeout = now - b.since() > config.battleTimeoutTicks();
        if (!defendersBroke && !attackersBroke && !timeout) return;
        boolean won = defendersBroke || timeout && sa / Math.max(1e-3f, b.startStrength()) > sd / Math.max(1e-3f, d0);
        int[] r0 = rosterStart.getOrDefault(b.id(), new int[]{alive.size(), def.size()});
        finishBattle(b, t, alive, won, Math.max(0, r0[0] - alive.size()), Math.max(0, r0[1] - def.size()), true, now);
    }

    private void resolveAbstract(Warband b, Settlement t, List<Persona> alive, List<Persona> def, long now) {
        List<Battle.Fighter> a = alive.stream().map(this::fighter).toList();
        List<Battle.Fighter> d = def.stream().map(this::fighter).toList();
        Battle.Result r = Battle.resolve(a, d, config.retreatRatio(), random(b.id(), now));
        int deadA = 0, deadD = 0;
        Map<UUID, Persona> byId = new HashMap<>();
        for (Persona p : alive) byId.put(p.id(), p);
        for (Persona p : def) byId.put(p.id(), p);
        List<Persona> killedDefenders = new ArrayList<>(), killedAttackers = new ArrayList<>();
        for (Map.Entry<UUID, Float> e : r.health().entrySet()) {
            Persona p = byId.get(e.getKey());
            if (p == null) continue;
            if (e.getValue() <= 0f) {
                if (b.members().contains(p.id())) { deadA++; killedAttackers.add(p); }
                else { deadD++; killedDefenders.add(p); }
            } else {
                p.setHealth(e.getValue());
            }
        }
        // Os sobreviventes de cada lado lembram de quem matou os seus (no máximo 3 lembranças por lado).
        List<Persona> survA = alive.stream().filter(p -> !r.died(p.id())).toList();
        List<Persona> survD = def.stream().filter(p -> !r.died(p.id())).toList();
        Optional<Key> defFaction = t.faction();
        for (Persona v : killedDefenders.subList(0, Math.min(3, killedDefenders.size()))) {
            sim.witness(kill(v, Subject.faction(b.faction()), t, now), survD, now);
        }
        if (defFaction.isPresent()) {
            for (Persona v : killedAttackers.subList(0, Math.min(3, killedAttackers.size()))) {
                sim.witness(kill(v, Subject.faction(defFaction.get()), t, now), survA, now);
            }
        }
        for (Persona p : killedAttackers) sim.killPersona(p, now);
        for (Persona p : killedDefenders) sim.killPersona(p, now);
        for (Persona p : killedAttackers) book.dropMember(b, p.id());
        finishBattle(b, t, survA, r.winner() == Battle.Winner.ATTACKERS, deadA, deadD, false, now);
    }

    private static Rumor kill(Persona victim, Subject actor, Settlement where, long now) {
        return new Rumor(UUID.randomUUID(), Deed.KILLED_KIN, actor, victim.asSubject(), victim.faction(),
                victim.home(), now, Optional.of(where.center()), 1f);
    }

    private void finishBattle(Warband b, Settlement t, List<Persona> survivors, boolean won, int deadA, int deadD,
                              boolean physical, long now) {
        defenseStart.remove(b.id());
        rosterStart.remove(b.id());
        b.setWon(won);
        if (won && !survivors.isEmpty()) plunder(b, t, survivors.size(), now);
        b.setPhase(Warband.Phase.RETURN, now);
        sim.bus().publish(new SimEvents.BattleFought(now, b.id(), b.home(), t.id(), won, deadA, deadD, physical,
                b.loot().values().stream().mapToInt(Integer::intValue).sum()));
    }

    /** Vencedores levam do estoque do alvo o que conseguem carregar, comida primeiro. */
    private void plunder(Warband b, Settlement t, int survivors, long now) {
        int capacity = survivors * config.carryPerFighter();
        List<Key> items = new ArrayList<>(t.stockpile().items());
        items.sort(Comparator.comparingInt((Key k) -> -sim.catalog().nutrition(k)).thenComparing(k -> -t.stockpile().count(k)));
        for (Key item : items) {
            if (capacity <= 0) break;
            int took = sim.stockOut(t, item, Math.min(capacity, t.stockpile().count(item)), StockReason.PLUNDERED, now);
            b.addLoot(item, took);
            capacity -= took;
        }
    }

    private void end(Warband b, long now, String why) {
        book.remove(b);
        defenseStart.remove(b.id());
        rosterStart.remove(b.id());
        sim.bus().publish(new SimEvents.RaidEnded(now, b.id(), b.home(), b.target(), why));
    }

    private Random random(UUID salt, long now) {
        return new Random(sim.data().seed() ^ salt.getMostSignificantBits() ^ salt.getLeastSignificantBits() * 31 ^ now);
    }
}
