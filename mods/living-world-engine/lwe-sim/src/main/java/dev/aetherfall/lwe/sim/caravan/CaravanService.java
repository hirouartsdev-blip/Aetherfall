package dev.aetherfall.lwe.sim.caravan;

import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.economy.Prices;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Routine;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Courier;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.war.Battle;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Caravanas terrestres (itens 3.2, 3.3 e 3.5).
 *
 * <p><b>Por que sai.</b> Uma vez por dia, de manhã, cada vila com nível de Aldeia ou mais olha as vilas amigas por
 * perto (mesma facção, mesma civilização ou civilização aliada/neutra de boa relação, nunca hostil) e vê se uma
 * delas precisa do que sobra em casa: material das obras, reserva do nível ou comida quando a outra está com fome.
 * A rota nasce da falta de um e da sobra do outro (vila de mina manda pedra e ferro, vila de fazenda manda comida).
 *
 * <p><b>Quem vai.</b> Um carroceiro (morador que não luta) e até {@link CaravanConfig#escorts()} guardas, sem tirar
 * a guarnição de casa. A carga sai do estoque na hora; as notícias da vila vão junto com o carroceiro.
 *
 * <p><b>Na estrada.</b> Longe dos jogadores, anda em números e pode ser emboscada: de noite por monstros, de dia por
 * bandidos, e por gente de uma vila hostil se passar perto dela. A luta é resolvida por {@link Battle} com a escolta
 * de verdade: quem morre, morre. Perto de um jogador, os corpos andam de verdade e a luta, se houver, é física.
 *
 * <p><b>Depois do ataque (3.3).</b> Quem sobrevive volta e conta quem atacou (lembrança e boato). Monstros e bandidos
 * deixam a carga espalhada na estrada; se foi perto e a vila tem guardas sobrando, ela manda uma patrulha até lá,
 * que enfrenta o que achar e recolhe o que sobrou. Ataque de outra facção vira queixa na diplomacia (motivo de guerra).
 *
 * <p><b>Chegada.</b> A carga entra no estoque do destino; o destino paga com o que sobra lá e falta na vila de
 * origem (entre vilas da mesma civilização é ajuda, não precisa empatar). Comércio entre civilizações diferentes
 * melhora a relação entre elas.
 */
public final class CaravanService {
    /** Quanto de cada item a vila nunca manda embora (o mesmo do comerciante). */
    public static final int KEEP = 32;
    /** Dias de comida que a vila guarda antes de mandar comida a outra. */
    public static final float FOOD_KEEP_DAYS = 5f, HUNGRY_DAYS = 3f;
    /** A carga largada na estrada apodrece ou some depois disto. */
    public static final long SPILL_DAYS = 5;

    /** Resultado de uma emboscada. */
    public record Ambush(UUID caravan, UUID home, String foe, Optional<Key> foeFaction, boolean held, int dead, int foesDead,
                         Map<Key, Integer> lost, Location where) {}

    private final WorldSim sim;
    private final CaravanBook book;
    private CaravanConfig config = CaravanConfig.DEFAULT;
    private final Map<UUID, Long> councilDay = new HashMap<>();
    private List<Settlement> councilRound = List.of();
    private int councilCursor;
    private Prices prices;
    /** Notícias que cada caravana leva (mensageiro sem corpo). Não vai para o save: no pior caso a notícia chega. */
    private final Map<UUID, UUID> news = new HashMap<>();
    private Object pricesFor;

    public CaravanService(WorldSim sim, CaravanBook book) {
        this.sim = sim;
        this.book = book;
    }

    public CaravanConfig config() { return config; }
    public void setConfig(CaravanConfig config) { this.config = config; }
    public CaravanBook book() { return book; }

    public Optional<Caravan> of(UUID persona) { return book.of(persona); }

    /** Preços (refeitos quando os comerciantes ou o catálogo mudam). */
    public Prices prices() {
        Object key = List.of(sim.tradeDefinitions(), sim.catalog());
        if (prices == null || !key.equals(pricesFor)) {
            prices = new Prices(sim.tradeDefinitions(), sim.catalog());
            pricesFor = key;
        }
        return prices;
    }

    /** Para onde o grupo anda agora: o destino (ou o lugar da emboscada) na ida, a vila na volta. */
    public Optional<Location> objective(Caravan c) {
        // Na banca da feira: a praça da vila de destino (vida da vila).
        if (sim.life().atFair(c)) return c.dest().flatMap(sim.communities()::settlement).map(Settlement::center);
        if (c.phase() == Caravan.Phase.RETURN) return sim.communities().settlement(c.home()).map(Settlement::center);
        return Optional.of(c.goal());
    }

    // ------------------------------------------------------------------ amizade entre vilas

    private Optional<Key> civOf(Settlement s) {
        return s.faction().flatMap(sim.definitions()::faction).flatMap(FactionDef::civilization);
    }

    /** As duas vilas comerciam: mesma facção, mesma civilização, ou civilizações aliadas/neutras em boa relação. */
    public boolean friendly(Settlement a, Settlement b) {
        if (a.faction().isEmpty() || b.faction().isEmpty()) return false;
        if (a.faction().equals(b.faction())) return true;
        Optional<Key> ca = civOf(a), cb = civOf(b);
        if (ca.isEmpty() || cb.isEmpty()) return false;
        if (ca.get().equals(cb.get())) return true;
        DiplomacyTable.Relation r = sim.diplomacy().get(ca.get(), cb.get(), sim.definitions());
        return r.status() == DiplomaticStatus.ALLIED || r.status() == DiplomaticStatus.NEUTRAL && r.score() >= 10;
    }

    private boolean sameCiv(Settlement a, Settlement b) {
        Optional<Key> ca = civOf(a), cb = civOf(b);
        return a.faction().equals(b.faction()) || ca.isPresent() && ca.equals(cb);
    }

    // ------------------------------------------------------------------ decisão diária

    /** Um pedaço da rodada diária: cada vila pensa em mandar caravana ou patrulha. */
    public boolean councilSlice(long now, Budget budget) {
        if (!config.enabled()) return true;
        int hour = Routine.hourOf(sim.dayTimeOf(now));
        if (hour < 6 || hour > 14) return true; // caravana sai de manhã
        if (councilCursor >= councilRound.size()) {
            councilRound = new ArrayList<>(sim.communities().settlements());
            councilCursor = 0;
        }
        long day = SimTime.day(now);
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

    /** A vila pensa hoje: primeiro manda patrulha atrás de carga perdida perto; senão, caravana. */
    public Optional<Caravan> council(Settlement s, long now) {
        if (!config.enabled() || s.abandoned() || book.size() >= config.maxCaravans()) return Optional.empty();
        if (book.from(s.id()).stream().anyMatch(k -> k.kind() != Caravan.Kind.ENVOY)) return Optional.empty();
        rot(now);
        Optional<Caravan> patrol = patrol(s, now);
        if (patrol.isPresent()) return patrol;
        if (s.tier().ordinal() < SettlementTier.HAMLET.ordinal()) return Optional.empty();
        Optional<Long> last = book.lastDeparture(s.id());
        if (last.isPresent() && now - last.get() < (long) config.everyDays() * SimTime.TICKS_PER_DAY) return Optional.empty();
        Settlement best = null;
        Map<Key, Integer> bestLoad = Map.of();
        float bestValue = config.minValue();
        for (Settlement o : sim.communities().settlements()) {
            if (o.id().equals(s.id()) || o.abandoned() || !friendly(s, o)) continue;
            if (!o.center().dimension().equals(s.center().dimension())) continue;
            double dist = s.center().horizontalDistance(o.center());
            if (dist > config.range()) continue;
            if (alive(o) == 0) continue;
            Map<Key, Integer> load = load(s, o);
            // Perto vale mais: a mesma carga para uma vila a 900 blocos conta como 70%.
            float value = worth(load, o) * (float) (1 - 0.3 * dist / config.range());
            if (value > bestValue) {
                bestValue = value;
                best = o;
                bestLoad = load;
            }
        }
        if (best == null) return Optional.empty();
        return depart(s, best, bestLoad, now);
    }

    /** Manda uma caravana agora (comando de administrador ou teste), se houver o que levar e quem levar. */
    public Optional<Caravan> send(Settlement from, Settlement to, long now) {
        if (from.id().equals(to.id()) || book.from(from.id()).stream().anyMatch(k -> k.kind() != Caravan.Kind.ENVOY)) return Optional.empty();
        Map<Key, Integer> load = load(from, to);
        if (load.isEmpty()) return Optional.empty();
        return depart(from, to, load, now);
    }

    private int alive(Settlement s) {
        int n = 0;
        for (UUID id : s.residentList()) if (sim.personas().get(id).filter(Persona::alive).isPresent()) n++;
        return n;
    }

    /** Quanto a carga vale para quem recebe: item que falta lá vale mais (preço com falta, até 3×). */
    public float worth(Map<Key, Integer> load, Settlement to) {
        float v = 0;
        for (var e : load.entrySet()) {
            int have = to.stockpile().count(e.getKey());
            v += prices().price(e.getKey(), have, have + e.getValue()) * e.getValue();
        }
        return v;
    }

    /** O que sobra em {@code from} e falta em {@code to}: material das obras e da reserva, e comida se o outro passa fome. */
    public Map<Key, Integer> load(Settlement from, Settlement to) {
        Map<Key, Integer> out = new LinkedHashMap<>();
        // demandOf já dá o que FALTA de cada item (obra em andamento e reserva do nível).
        Map<Key, Integer> wantTo = sim.demandOf(to), wantFrom = sim.demandOf(from);
        Map<Key, Integer> reserveFrom = sim.villages().suppliesFor(from);
        int room = config.maxItems();
        for (var e : wantTo.entrySet()) {
            if (room <= 0) break;
            Key k = e.getKey();
            int miss = e.getValue();
            if (miss <= 0 || wantFrom.getOrDefault(k, 0) > 0) continue; // falta em casa também: não manda
            int spare = from.stockpile().count(k) - Math.max(KEEP, reserveFrom.getOrDefault(k, 0));
            int n = Math.min(room, Math.min(miss, spare));
            if (n > 0) {
                out.merge(k, n, Integer::sum);
                room -= n;
                miss -= n;
            }
            // Falta carvão vegetal para as naves: carvão mineral serve igual (ShipSupply aceita os dois).
            if (k.equals(dev.aetherfall.lwe.sim.economy.PortReserve.CHARCOAL) && miss > 0 && room > 0) {
                Key coal = dev.aetherfall.lwe.sim.economy.PortReserve.COAL;
                int coalSpare = from.stockpile().count(coal) - Math.max(KEEP, reserveFrom.getOrDefault(coal, 0));
                int c = Math.min(room, Math.min(miss, coalSpare));
                if (c > 0) {
                    out.merge(coal, c, Integer::sum);
                    room -= c;
                }
            }
        }
        // Comida para quem está com fome, sem deixar a casa abaixo da reserva.
        if (room > 0 && sim.reserveDays(to) < HUNGRY_DAYS && sim.reserveDays(from) > FOOD_KEEP_DAYS + 1) {
            float daily = sim.dailyFoodPoints();
            float sparePoints = (sim.reserveDays(from) - FOOD_KEEP_DAYS) * alive(from) * daily;
            float needPoints = (HUNGRY_DAYS + 1 - sim.reserveDays(to)) * Math.max(1, alive(to)) * daily;
            float points = Math.min(sparePoints, needPoints);
            List<Key> foods = new ArrayList<>(from.stockpile().items());
            foods.removeIf(k -> sim.catalog().nutrition(k) <= 0);
            foods.sort(Comparator.comparingInt((Key k) -> -sim.catalog().nutrition(k)));
            for (Key f : foods) {
                if (points <= 0 || room <= 0) break;
                int nut = sim.catalog().nutrition(f);
                int have = from.stockpile().count(f) - out.getOrDefault(f, 0);
                int n = Math.min(room, Math.min(have, (int) Math.ceil(points / nut)));
                if (n <= 0) continue;
                out.merge(f, n, Integer::sum);
                room -= n;
                points -= n * nut;
            }
        }
        return out;
    }

    private Optional<Caravan> depart(Settlement from, Settlement to, Map<Key, Integer> load, long now) {
        List<Persona> people = new ArrayList<>();
        for (UUID id : from.residentList()) {
            sim.personas().get(id).filter(Persona::alive).filter(p -> !sim.isAway(p.id())).ifPresent(people::add);
        }
        Persona driver = people.stream().filter(p -> !sim.war().isFighter(p)).findFirst().orElse(null);
        if (driver == null) return Optional.empty();
        List<Persona> escort = spareFighters(from, people, config.escorts());
        List<UUID> members = new ArrayList<>();
        members.add(driver.id());
        escort.forEach(p -> members.add(p.id()));
        Map<Key, Integer> cargo = new LinkedHashMap<>();
        for (var e : load.entrySet()) {
            int n = sim.stockOut(from, e.getKey(), e.getValue(), StockReason.WITHDRAWN, now);
            if (n > 0) cargo.put(e.getKey(), n);
        }
        if (cargo.isEmpty()) return Optional.empty();
        Caravan c = new Caravan(UUID.randomUUID(), Caravan.Kind.TRADE, from.faction(), from.id(), Optional.of(to.id()),
                to.center(), members, Optional.of(driver.id()), cargo, from.center(), now);
        book.add(c);
        book.departed(from.id(), now);
        // As notícias da vila vão com a caravana. Sem "carregador" no mensageiro: ele levaria o carroceiro direto ao
        // destino ao chegar (teleporte). Se a caravana morrer toda, as notícias se perdem (ver lostAll).
        var courier = sim.dispatchCourier(Courier.Kind.CARAVAN, from, to, now, config.speedPerHour() / 1000.0, Optional.empty());
        news.put(c.id(), courier.id());
        sim.bus().publish(new CaravanEvents.Departed(now, c.id(), from.id(), to.id(), members.size() - 1, Map.copyOf(cargo)));
        return Optional.of(c);
    }

    /** Lutadores que podem sair sem tirar a guarnição (um terço fica sempre). */
    private List<Persona> spareFighters(Settlement s, List<Persona> people, int max) {
        List<Persona> fighters = new ArrayList<>();
        for (Persona p : people) if (sim.war().isFighter(p)) fighters.add(p);
        int keep = (int) Math.ceil(fighters.size() / 3.0);
        int n = Math.max(0, Math.min(max, fighters.size() - keep));
        fighters.sort(Comparator.comparingDouble((Persona p) -> -sim.war().fighter(p).strength()));
        return new ArrayList<>(fighters.subList(0, n));
    }

    // ------------------------------------------------------------------ emissários (4.2)

    /**
     * Manda um emissário (morador que não luta) e um guarda, se houver, levar uma proposta ({@code purpose}: "paz" ou
     * "aliança") até {@code to}. Vazio se não há quem mandar.
     */
    public Optional<Caravan> sendEnvoy(Settlement from, Settlement to, String purpose, long now) {
        List<Persona> people = new ArrayList<>();
        for (UUID id : from.residentList()) {
            sim.personas().get(id).filter(Persona::alive).filter(p -> !sim.isAway(p.id())).ifPresent(people::add);
        }
        // O emissário é o líder, se não luta; senão, quem não luta.
        Persona envoy = from.leader().flatMap(sim.personas()::get).filter(people::contains)
                .filter(p -> !sim.war().isFighter(p)).orElse(null);
        if (envoy == null) envoy = people.stream().filter(p -> !sim.war().isFighter(p)).findFirst().orElse(null);
        if (envoy == null) return Optional.empty();
        List<UUID> members = new ArrayList<>();
        members.add(envoy.id());
        spareFighters(from, people, 1).forEach(g -> members.add(g.id()));
        Caravan c = new Caravan(UUID.randomUUID(), Caravan.Kind.ENVOY, from.faction(), from.id(), Optional.of(to.id()), to.center(),
                members, Optional.of(envoy.id()), Map.of(), from.center(), now);
        c.setFoe(purpose);
        book.add(c);
        sim.bus().publish(new CaravanEvents.EnvoySent(now, c.id(), from.id(), to.id(), purpose, envoy.id()));
        return Optional.of(c);
    }

    /** Refugiados (já sem casa) andam até {@code to}, onde vão morar. */
    public Caravan sendMigrants(Settlement from, Settlement to, List<Persona> people, long now) {
        Caravan c = new Caravan(UUID.randomUUID(), Caravan.Kind.MIGRANTS, to.faction(), from.id(), Optional.of(to.id()), to.center(),
                people.stream().map(Persona::id).toList(), Optional.empty(), Map.of(), from.center(), now);
        book.add(c);
        sim.bus().publish(new CaravanEvents.RefugeesLeft(now, c.id(), from.id(), to.id(), people.size()));
        return c;
    }

    // ------------------------------------------------------------------ patrulha (3.3)

    /** Carga perdida que a vila já sabe que existe, perto de casa, de monstros ou bandidos: manda guardas buscar. */
    private Optional<Caravan> patrol(Settlement s, long now) {
        for (CaravanBook.Spill sp : book.spills()) {
            if (!sp.home().equals(s.id()) || now < sp.tick()) continue; // tick = quando a vila ficou sabendo
            if (sp.foe().startsWith("faction:")) continue; // outra facção: é assunto da diplomacia
            if (s.center().horizontalDistance(sp.where()) > config.patrolReach()) continue;
            List<Persona> people = new ArrayList<>();
            for (UUID id : s.residentList()) {
                sim.personas().get(id).filter(Persona::alive).filter(p -> !sim.isAway(p.id())).ifPresent(people::add);
            }
            List<Persona> guards = spareFighters(s, people, 3);
            if (guards.size() < 2) return Optional.empty();
            Caravan c = new Caravan(UUID.randomUUID(), Caravan.Kind.PATROL, s.faction(), s.id(), Optional.empty(), sp.where(),
                    guards.stream().map(Persona::id).toList(), Optional.empty(), Map.of(), s.center(), now);
            c.setFoe(sp.foe());
            book.add(c);
            sim.bus().publish(new CaravanEvents.PatrolSent(now, c.id(), s.id(), sp.foe(), guards.size(), sp.where()));
            return Optional.of(c);
        }
        return Optional.empty();
    }

    private void rot(long now) {
        for (CaravanBook.Spill sp : book.spills()) {
            if (now - sp.tick() > SPILL_DAYS * SimTime.TICKS_PER_DAY) book.removeSpill(sp);
        }
    }

    // ------------------------------------------------------------------ estrada

    public boolean roadSlice(long now, Budget budget) {
        for (Caravan c : book.all()) {
            if (!budget.hasTime()) return false;
            step(c, now);
        }
        return true;
    }

    /** Avança todos os grupos até {@code now} (testes e comandos). */
    public void advance(long now) {
        for (Caravan c : book.all()) step(c, now);
    }

    private List<Persona> members(Caravan c) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : c.members()) sim.personas().get(id).filter(Persona::alive).ifPresent(out::add);
        return out;
    }

    public void step(Caravan c, long now) {
        for (UUID id : List.copyOf(c.members())) {
            if (sim.personas().get(id).filter(Persona::alive).isEmpty()) book.dropMember(c, id);
        }
        List<Persona> alive = members(c);
        Optional<Settlement> home = sim.communities().settlement(c.home());
        if (alive.isEmpty()) {
            lostAll(c, now);
            return;
        }
        if (home.isEmpty() && c.kind() != Caravan.Kind.MIGRANTS) {
            finish(c, now, "a vila de origem não existe mais");
            return;
        }
        Optional<Settlement> dest = c.dest().flatMap(sim.communities()::settlement);
        if (c.kind() == Caravan.Kind.MIGRANTS && (dest.isEmpty() || dest.get().abandoned())) {
            finish(c, now, "o lugar para onde iam não existe mais");
            return;
        }
        if (c.kind() == Caravan.Kind.ENVOY && c.phase() == Caravan.Phase.OUTBOUND && (dest.isEmpty() || dest.get().abandoned()))
            c.setPhase(Caravan.Phase.RETURN);
        if (c.kind() == Caravan.Kind.TRADE && c.phase() == Caravan.Phase.OUTBOUND
                && (dest.isEmpty() || dest.get().abandoned() || !friendly(home.get(), dest.get()))) {
            c.setPhase(Caravan.Phase.RETURN); // destino sumiu ou virou inimigo: volta com a carga
        }
        // Mercador da feira (vida da vila): já chegou e ainda é dia de feira; fica na praça até as 21h.
        if (sim.life().holdAndMark(c, now)) {
            c.setPosition(c.position(), now);
            return;
        }
        Location to = objective(c).orElse(c.goal());
        boolean bodies = false;
        for (Persona p : alive) bodies |= sim.isEmbodied(p.id());
        float hours = move(c, alive, to, bodies, now);
        if (!bodies && hours > 0 && danger(c, alive, hours, now)) return;
        // Chegou: perto do centro (16 blocos numa vila de verdade; menos numa vila pequena).
        double arrive = c.phase() == Caravan.Phase.RETURN ? home.map(CaravanService::reach).orElse(16.0) : dest.map(CaravanService::reach).orElse(16.0);
        if (c.position().horizontalDistance(to) > arrive) return;
        if (c.phase() == Caravan.Phase.OUTBOUND) {
            if (c.kind() == Caravan.Kind.TRADE) arrive(c, home.get(), dest.get(), now);
            else if (c.kind() == Caravan.Kind.MIGRANTS) {
                if (dest.isPresent() && !dest.get().abandoned()) {
                    for (Persona p : alive) sim.moveIn(dest.get(), p);
                    sim.bus().publish(new CaravanEvents.RefugeesArrived(now, c.id(), dest.get().id(), alive.size()));
                }
                finish(c, now, "os refugiados chegaram");
                return;
            } else if (c.kind() == Caravan.Kind.ENVOY) {
                if (dest.isPresent()) sim.bus().publish(new CaravanEvents.EnvoyArrived(now, c.id(), home.get().id(), dest.get().id(), c.foe()));
            } else search(c, alive, now);
            c.setPhase(Caravan.Phase.RETURN);
        } else if (home.isPresent()) {
            Settlement h = home.get();
            for (var e : c.unloadCargo().entrySet()) sim.stockIn(h, e.getKey(), e.getValue(), StockReason.RETURNED, now);
            for (var e : c.unloadPayment().entrySet()) sim.stockIn(h, e.getKey(), e.getValue(), StockReason.TRADED, now);
            finish(c, now, switch (c.kind()) {
                case PATROL -> "a patrulha voltou";
                case ENVOY -> "o emissário voltou";
                default -> "a caravana voltou";
            });
        }
    }

    private static double reach(Settlement s) {
        return Math.min(16, Math.max(4, s.radius() / 2.0));
    }

    /** Anda até {@code dest}; devolve as horas andadas em números (0 se andou com corpos). */
    private float move(Caravan c, List<Persona> alive, Location dest, boolean bodies, long now) {
        if (bodies) {
            double x = 0, y = 0, z = 0;
            int n = 0;
            for (Persona p : alive) {
                if (!sim.isEmbodied(p.id())) continue;
                x += p.location().x(); y += p.location().y(); z += p.location().z();
                n++;
            }
            Location here = new Location(c.position().dimension(), x / n, y / n, z / n);
            c.setPosition(here, now);
            for (Persona p : alive) if (!sim.isEmbodied(p.id())) sim.movePersona(p, scatter(here, p.id()));
            return 0;
        }
        float hours = Math.min(24f, (now - c.moved()) / 1000f);
        if (hours <= 0) return 0;
        Location from = c.position();
        double dist = from.horizontalDistance(dest);
        // Pela estrada entre as duas vilas, a carroça anda 50% mais depressa (item 2.4).
        double speed = config.speedPerHour() * (onHighway(c) ? 1.5 : 1.0);
        double step = Math.min(dist, speed * hours);
        double f = dist <= 0 ? 1 : step / dist;
        Location next = new Location(from.dimension(), from.x() + (dest.x() - from.x()) * f,
                from.y() + (dest.y() - from.y()) * f, from.z() + (dest.z() - from.z()) * f);
        c.setPosition(next, now);
        for (Persona p : alive) sim.movePersona(p, scatter(next, p.id()));
        return (float) (step / Math.max(1, speed));
    }

    /** A caravana anda entre duas vilas ligadas por estrada pronta. */
    private boolean onHighway(Caravan c) {
        return c.dest().filter(d -> sim.highways().linked(c.home(), d)).isPresent();
    }

    private static Location scatter(Location c, UUID id) {
        long h = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
        double a = (h & 0xFFFF) / 65536.0 * Math.PI * 2, r = 1 + ((h >>> 16) & 0xFF) / 255.0 * 3;
        return new Location(c.dimension(), c.x() + Math.cos(a) * r, c.y(), c.z() + Math.sin(a) * r);
    }

    /** Vilas hostis (com gente) cujo povo alcança este ponto da estrada. */
    private List<Settlement> hostileNear(Caravan c, Settlement home) {
        List<Settlement> out = new ArrayList<>();
        for (Settlement o : sim.communities().settlements()) {
            if (o.abandoned() || !sim.war().hostile(home, o)) continue;
            if (!o.center().dimension().equals(c.position().dimension())) continue;
            if (o.center().horizontalDistance(c.position()) > config.hostileReach()) continue;
            out.add(o);
        }
        return out;
    }

    /** Sorteia se o grupo foi emboscado nestas horas de estrada; devolve true se o grupo acabou. */
    private boolean danger(Caravan c, List<Persona> alive, float hours, long now) {
        Settlement home = sim.communities().settlement(c.home()).orElse(null);
        if (home == null) return false;
        boolean night = isNight(now);
        // Na estrada pronta entre as duas vilas, menos emboscada de monstro (chão limpo, gente passando).
        float wild = config.riskPerHour() * (night ? config.nightRisk() : 1f) * (onHighway(c) ? 0.6f : 1f);
        List<Settlement> enemies = hostileNear(c, home);
        float raid = config.hostileRisk() * enemies.size();
        // Patrulha armada assusta bandido: só monstros arriscam.
        if (c.kind() != Caravan.Kind.TRADE) raid = 0;
        double p = 1 - Math.pow(1 - Math.min(0.9, wild + raid), hours);
        Random random = random(c.id(), now);
        if (random.nextDouble() >= p) return false;
        Settlement foeHome = null;
        if (!enemies.isEmpty() && random.nextFloat() < raid / (wild + raid)) {
            foeHome = enemies.get(random.nextInt(enemies.size()));
        }
        return ambush(c, alive, foeHome, night ? "monstros" : "bandidos", random, now).dead() >= alive.size();
    }

    private boolean isNight(long now) {
        int h = Routine.hourOf(sim.dayTimeOf(now));
        return h >= 19 || h < 5;
    }

    /** Uma emboscada: luta em números; quem perde, perde gente e carga. Público para testes e comandos. */
    public Ambush ambush(Caravan c, List<Persona> alive, Settlement foeHome, String wildFoe, Random random, long now) {
        c.ambushed();
        List<Battle.Fighter> foes = new ArrayList<>();
        List<Persona> raiders = new ArrayList<>();
        String foe;
        if (foeHome != null) {
            foe = "faction:" + foeHome.faction().map(Key::toString).orElse("?");
            for (Persona p : sim.war().defenders(foeHome)) if (sim.war().isFighter(p)) raiders.add(p);
            raiders.sort(Comparator.comparingDouble((Persona p) -> -sim.war().fighter(p).strength()));
            raiders = new ArrayList<>(raiders.subList(0, Math.min(raiders.size(), 2 + random.nextInt(3))));
            for (Persona p : raiders) foes.add(sim.war().fighter(p));
        } else {
            foe = wildFoe;
            boolean monsters = wildFoe.equals("monstros");
            int n = monsters ? 2 + random.nextInt(4) : 2 + random.nextInt(3);
            float power = monsters ? 0.9f : 1.1f;
            for (int i = 0; i < n; i++) foes.add(new Battle.Fighter(new UUID(c.id().getMostSignificantBits(), i + 7L * c.ambushes()),
                    power, 1f, 1f));
        }
        if (foes.isEmpty()) { // a vila inimiga não tinha ninguém para mandar
            foe = wildFoe;
            foes.add(new Battle.Fighter(new UUID(c.id().getMostSignificantBits(), 99), 0.9f, 1f, 1f));
            raiders.clear();
            foeHome = null;
        }
        List<Battle.Fighter> ours = alive.stream().map(sim.war()::fighter).toList();
        Battle.Result r = Battle.resolve(foes, ours, 0.45f, random);
        boolean held = r.winner() == Battle.Winner.DEFENDERS;
        Settlement home = sim.communities().settlement(c.home()).orElseThrow();
        Optional<Key> foeFaction = foeHome == null ? Optional.empty() : foeHome.faction();
        List<Persona> dead = new ArrayList<>(), survivors = new ArrayList<>();
        for (Persona p : alive) {
            float h = r.health().getOrDefault(p.id(), p.health());
            if (h <= 0f) dead.add(p);
            else { p.setHealth(h); survivors.add(p); }
        }
        int foesDead = 0;
        for (Persona p : raiders) {
            float h = r.health().getOrDefault(p.id(), p.health());
            if (h <= 0f) { foesDead++; }
            else p.setHealth(h);
        }
        for (UUID id : r.dead()) if (raiders.stream().noneMatch(p -> p.id().equals(id)) && alive.stream().noneMatch(p -> p.id().equals(id))) foesDead++;
        // Quem sobreviveu viu quem atacou (os monstros não têm rosto para lembrar; facção tem).
        if (foeFaction.isPresent()) {
            Rumor fact = new Rumor(UUID.randomUUID(), Deed.ATTACKED_COMMUNITY, Subject.faction(foeFaction.get()),
                    Subject.settlement(home.id()), home.faction(), Optional.of(home.id()), now, Optional.of(c.position()), 0.8f);
            sim.witness(fact, survivors, now);
            for (Persona v : dead.subList(0, Math.min(2, dead.size()))) {
                sim.witness(new Rumor(UUID.randomUUID(), Deed.KILLED_KIN, Subject.faction(foeFaction.get()), v.asSubject(),
                        v.faction(), v.home(), now, Optional.of(c.position()), 1f), survivors, now);
            }
            if (c.faction().isPresent()) {
                for (Persona p : raiders) {
                    if (r.died(p.id())) sim.witness(new Rumor(UUID.randomUUID(), Deed.KILLED_KIN, Subject.faction(c.faction().get()),
                            p.asSubject(), p.faction(), p.home(), now, Optional.of(c.position()), 1f),
                            raiders.stream().filter(x -> !r.died(x.id())).toList(), now);
                }
            }
        }
        for (Persona p : dead) { book.dropMember(c, p.id()); sim.killPersona(p, now); }
        for (Persona p : raiders) if (r.died(p.id())) sim.killPersona(p, now);
        Map<Key, Integer> lost = Map.of();
        if (!held) {
            // Perdeu: a carga fica com quem atacou (facção ou bandido) ou espalhada na estrada (monstros).
            lost = c.lose(survivors.isEmpty() ? 1f : 0.5f + random.nextFloat() * 0.4f);
            if (foeHome != null) {
                for (var e : lost.entrySet()) sim.stockIn(foeHome, e.getKey(), e.getValue(), StockReason.LOOT, now);
            } else if (!lost.isEmpty()) {
                Map<Key, Integer> left = new LinkedHashMap<>();
                // Bandido leva metade e larga o resto; monstro não leva nada.
                float keep = foe.equals("bandidos") ? 0.5f : 1f;
                lost.forEach((k, n) -> { int m = Math.round(n * keep); if (m > 0) left.put(k, m); });
                // A vila só fica sabendo quando um sobrevivente chega em casa, ou um dia depois (a caravana não voltou).
                double back = c.position().horizontalDistance(home.center());
                long knows = survivors.isEmpty() ? now + SimTime.TICKS_PER_DAY
                        : now + (long) (back / Math.max(1, config.speedPerHour()) * 1000);
                if (!left.isEmpty() || c.kind() == Caravan.Kind.TRADE)
                    book.spill(new CaravanBook.Spill(home.id(), c.position(), left, knows, foe));
            }
            if (!survivors.isEmpty()) c.setPhase(Caravan.Phase.RETURN);
        }
        Ambush a = new Ambush(c.id(), home.id(), foe, foeFaction, held, dead.size(), foesDead, lost, c.position());
        sim.bus().publish(new CaravanEvents.Ambushed(now, c.id(), home.id(), foe, foeFaction, held, dead.size(), foesDead,
                Map.copyOf(lost), c.position(), c.kind() == Caravan.Kind.PATROL));
        if (survivors.isEmpty()) lostAll(c, now);
        return a;
    }

    /** A patrulha chegou ao lugar: enfrenta o que ainda está lá e recolhe a carga. */
    private void search(Caravan c, List<Persona> alive, long now) {
        Random random = random(c.id(), now);
        CaravanBook.Spill spill = null;
        for (CaravanBook.Spill sp : book.spills()) {
            if (sp.home().equals(c.home()) && sp.where().horizontalDistance(c.goal()) < 8) spill = sp;
        }
        boolean held = true;
        // Metade das vezes quem atacou ainda está por lá.
        if (random.nextBoolean()) held = ambush(c, alive, null, c.foe().isEmpty() ? "monstros" : c.foe(), random, now).held();
        if (spill != null) {
            book.removeSpill(spill);
            if (held) spill.items().forEach(c::addPayment);
        }
        sim.bus().publish(new CaravanEvents.PatrolDone(now, c.id(), c.home(), held,
                held && spill != null ? Map.copyOf(spill.items()) : Map.of()));
    }

    /** Chegou ao destino: entrega, recebe o pagamento e o destino fica sabendo de quem chegou. */
    private void arrive(Caravan c, Settlement home, Settlement dest, long now) {
        Map<Key, Integer> cargo = c.unloadCargo();
        Map<Key, Integer> delivered = new LinkedHashMap<>();
        Map<Key, Integer> back = new LinkedHashMap<>();
        for (var e : cargo.entrySet()) {
            int in = sim.stockIn(dest, e.getKey(), e.getValue(), StockReason.TRADED, now);
            if (in > 0) delivered.put(e.getKey(), in);
            if (in < e.getValue()) back.merge(e.getKey(), e.getValue() - in, Integer::sum); // não coube: volta
        }
        back.forEach(c::addCargo);
        float value = prices().value(delivered);
        // Pagamento: primeiro em esmeraldas (a moeda das vilas), até o valor entregue; o que faltar, em mercadoria
        // (o que sobra lá e falta aqui). Entre civilizações diferentes, nunca mais que o valor entregue.
        boolean kin = sameCiv(home, dest);
        Map<Key, Integer> paid = new LinkedHashMap<>();
        int coins = dev.aetherfall.lwe.sim.economy.Treasury.withdraw(sim, dest, value, now);
        if (coins > 0) {
            // As esmeraldas voltam com a caravana (e podem ser perdidas numa emboscada, como o resto do pagamento).
            paid.put(dev.aetherfall.lwe.sim.economy.Treasury.EMERALD, coins);
            c.addPayment(dev.aetherfall.lwe.sim.economy.Treasury.EMERALD, coins);
        }
        Map<Key, Integer> pay = load(dest, home);
        float budget = kin ? Float.MAX_VALUE : value - coins * dev.aetherfall.lwe.sim.economy.Treasury.VALUE;
        for (var e : pay.entrySet()) {
            if (budget <= 0.01f) break;
            float unit = Math.max(0.01f, prices().base(e.getKey()));
            int n = Math.min(e.getValue(), (int) Math.floor(budget / unit));
            n = sim.stockOut(dest, e.getKey(), n, StockReason.TRADED, now);
            if (n <= 0) continue;
            paid.put(e.getKey(), n);
            c.addPayment(e.getKey(), n);
            budget -= n * unit;
        }
        if (!kin) {
            // Comércio honesto entre civilizações aproxima os dois povos.
            Optional<Key> ca = civOf(home), cb = civOf(dest);
            if (ca.isPresent() && cb.isPresent() && !ca.equals(cb)) {
                DiplomacyTable.Relation r = sim.diplomacy().get(ca.get(), cb.get(), sim.definitions());
                if (!r.status().isHostile()) sim.diplomacy().set(ca.get(), cb.get(), r.status(), r.score() + 2f, r.since());
            }
        }
        sim.bus().publish(new CaravanEvents.Arrived(now, c.id(), home.id(), dest.id(), Map.copyOf(delivered), Map.copyOf(paid)));
    }

    private void lostAll(Caravan c, long now) {
        UUID courier = news.remove(c.id());
        if (courier != null) sim.intercept(courier, now);
        Settlement home = sim.communities().settlement(c.home()).orElse(null);
        Map<Key, Integer> left = c.lose(1f);
        if (home != null && !left.isEmpty() && c.kind() == Caravan.Kind.TRADE) {
            book.spill(new CaravanBook.Spill(home.id(), c.position(), left, now + SimTime.TICKS_PER_DAY,
                    c.foe().isEmpty() ? "monstros" : c.foe()));
        }
        finish(c, now, "ninguém voltou");
    }

    private void finish(Caravan c, long now, String why) {
        book.remove(c);
        news.remove(c.id());
        sim.bus().publish(new CaravanEvents.Ended(now, c.id(), c.home(), c.kind() != Caravan.Kind.TRADE, why));
    }

    private Random random(UUID salt, long now) {
        return new Random(sim.data().seed() ^ salt.getMostSignificantBits() ^ salt.getLeastSignificantBits() * 31 ^ now * 0x9E3779B97F4A7C15L);
    }
}
