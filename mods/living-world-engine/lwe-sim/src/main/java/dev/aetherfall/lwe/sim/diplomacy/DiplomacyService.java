package dev.aetherfall.lwe.sim.diplomacy;

import dev.aetherfall.lwe.sim.caravan.CaravanEvents;
import dev.aetherfall.lwe.sim.civ.CivilizationDef;
import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.SimEvents;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Ciclo diplomático entre povos (item 4.1): neutro → tensão → guerra → trégua → negociação → paz → aliança.
 *
 * <p><b>Guerra só com motivo.</b> Queixas nascem de fatos: caravana atacada, vila atacada, terras que se encostam,
 * aliança com o inimigo. Cada queixa sobe a tensão; a tensão cai sozinha com o tempo e com comércio. Um povo só
 * declara guerra se tiver uma queixa de peso, tensão alta, tiver passado o tempo mínimo de paz desde a última
 * guerra, e mesmo assim só às vezes (a chance depende de {@link DiplomacyConfig#intensity()} e de quão militarista
 * é o povo). O motivo fica registrado.
 *
 * <p><b>Guerra custa.</b> Cada dia de guerra gasta comida e flechas das vilas dos dois povos e cansa os dois lados;
 * mortos cansam mais. Quem cansa primeiro pede trégua. Na trégua ninguém ataca (as tropas, as naves e os guardas
 * param de se ver como inimigos). Depois vêm os emissários e a paz. Povos em paz que comerciam muito, ou que
 * lutam contra o mesmo inimigo, viram aliados.
 *
 * <p><b>Saque por fome.</b> Fora da guerra, só um povo hostil e com fome em casa ataca (e isso vira queixa do outro).
 */
public final class DiplomacyService {
    /** Peso mínimo da queixa mais forte para pensar em guerra. */
    public static final float CASUS_BELLI = 15f;
    /** Tensão a partir da qual dois povos neutros passam a se ver como hostis. */
    public static final float TENSE = 30f;
    /** Uma queixa some depois disto. */
    public static final long GRIEVANCE_DAYS = 30;

    private final WorldSim sim;
    private final RelationsBook book;
    private DiplomacyConfig config = DiplomacyConfig.DEFAULT;
    private long lastDay = Long.MIN_VALUE;
    /** Emissário na estrada para cada par de povos (não vai para o save: se o servidor reiniciar, sai outro). */
    private final Map<String, UUID> envoys = new java.util.HashMap<>();
    private final Map<UUID, String> envoyPair = new java.util.HashMap<>();

    public DiplomacyService(WorldSim sim, RelationsBook book) {
        this.sim = sim;
        this.book = book;
        sim.bus().subscribe(CaravanEvents.Ambushed.class, this::onAmbush);
        sim.bus().subscribe(SimEvents.BattleFought.class, this::onBattle);
        sim.bus().subscribe(CaravanEvents.EnvoyArrived.class, this::onEnvoy);
        sim.bus().subscribe(CaravanEvents.Ended.class, e -> {
            String pair = envoyPair.remove(e.caravan());
            if (pair != null) envoys.remove(pair, e.caravan());
        });
    }

    public DiplomacyConfig config() { return config; }
    public void setConfig(DiplomacyConfig config) { this.config = config; }
    public RelationsBook book() { return book; }

    // ------------------------------------------------------------------ consultas

    public Optional<Key> civOf(Settlement s) {
        return s.faction().flatMap(sim.definitions()::faction).flatMap(FactionDef::civilization);
    }

    public DiplomaticStatus status(Key a, Key b) {
        return sim.diplomacy().get(a, b, sim.definitions()).status();
    }

    /**
     * {@code home} pode mandar tropa contra {@code target}? Só em guerra declarada, ou por fome contra um povo hostil.
     */
    public boolean mayRaid(Settlement home, Settlement target) {
        Optional<Key> ca = civOf(home), cb = civOf(target);
        if (ca.isEmpty() || cb.isEmpty() || ca.get().equals(cb.get())) return false;
        DiplomaticStatus st = status(ca.get(), cb.get());
        if (st == DiplomaticStatus.WAR) return true;
        return st == DiplomaticStatus.HOSTILE && config.factor() > 0 && sim.reserveDays(home) < 1f
                && target.stockpile().items().stream().anyMatch(sim.catalog()::isFood);
    }

    // ------------------------------------------------------------------ queixas

    /** {@code by} se sente ofendido por {@code against}. Sobe a tensão entre os dois. */
    public void grieve(Key by, Key against, Motive motive, float weight, long now) {
        if (by.equals(against) || weight <= 0) return;
        RelationsBook.Bond b = book.bond(by, against);
        b.grievances.add(new RelationsBook.Grievance(by, against, motive, weight, now));
        while (b.grievances.size() > 8) b.grievances.remove(0);
        b.tension = Math.min(100, b.tension + weight * 0.8f);
        DiplomacyTable.Relation r = sim.diplomacy().get(by, against, sim.definitions());
        sim.diplomacy().set(by, against, r.status(), r.score() - weight * 0.3f, r.since());
        sim.bus().publish(new DiplomacyEvents.GrievanceAdded(now, by, against, motive, weight));
    }

    private void onAmbush(CaravanEvents.Ambushed e) {
        if (e.foeFaction().isEmpty()) return;
        Optional<Key> victim = sim.communities().settlement(e.home()).flatMap(this::civOf);
        Optional<Key> foe = sim.definitions().faction(e.foeFaction().get()).flatMap(FactionDef::civilization);
        if (victim.isEmpty() || foe.isEmpty() || victim.equals(foe)) return;
        if (status(victim.get(), foe.get()) == DiplomaticStatus.WAR) {
            RelationsBook.Bond b = book.bond(victim.get(), foe.get());
            b.tire(victim.get(), 3 * e.dead() + 2);
            b.tire(foe.get(), 3 * e.foesDead());
            return;
        }
        grieve(victim.get(), foe.get(), Motive.CARAVAN_ATTACKED, 25 + 10 * e.dead(), e.tick());
    }

    private void onBattle(SimEvents.BattleFought e) {
        Optional<Key> attacker = sim.communities().settlement(e.home()).flatMap(this::civOf);
        Optional<Key> defender = sim.communities().settlement(e.target()).flatMap(this::civOf);
        if (attacker.isEmpty() || defender.isEmpty() || attacker.equals(defender)) return;
        if (status(attacker.get(), defender.get()) == DiplomaticStatus.WAR) {
            RelationsBook.Bond b = book.bond(attacker.get(), defender.get());
            b.tire(attacker.get(), 2 + 4 * e.attackersDead());
            b.tire(defender.get(), 2 + 4 * e.defendersDead() + (e.attackersWon() ? 3 : 0));
            if (e.attackersWon() && config.conquest()) {
                Settlement home = sim.communities().settlement(e.home()).orElse(null);
                Settlement target = sim.communities().settlement(e.target()).orElse(null);
                if (home != null && target != null && home.faction().isPresent()) {
                    if (conquer(target, home.faction().get(), e.tick())) b.tire(defender.get(), 25);
                }
            }
            return;
        }
        // Ataque fora da guerra (saque por fome): a vítima guarda a queixa.
        grieve(defender.get(), attacker.get(), Motive.RAID, 30 + 6 * e.defendersDead(), e.tick());
    }

    // ------------------------------------------------------------------ conquista (4.6)

    /**
     * A vila vencida, sem nenhum defensor armado de pé, passa para a facção vencedora em vez de sumir. Quem pode
     * pertencer à facção nova fica (e lembra do ataque: rancor); quem não pode (Villagers numa vila tomada pelos
     * Pillagers) vai embora a pé, como refugiado, para a vila mais perto do próprio povo. Sem refúgio, fica sem casa.
     * Devolve se conquistou.
     */
    public boolean conquer(Settlement target, Key winner, long now) {
        if (target.faction().filter(winner::equals).isPresent()) return false;
        List<Persona> alive = new ArrayList<>();
        for (UUID id : target.residentList()) sim.personas().get(id).filter(Persona::alive).ifPresent(alive::add);
        for (Persona p : sim.war().defenders(target)) if (sim.war().isFighter(p)) return false; // ainda há quem lute
        if (alive.isEmpty()) return false;
        Optional<Key> old = target.faction();
        Optional<FactionDef> def = sim.definitions().faction(winner);
        List<Persona> refugees = new ArrayList<>();
        for (Persona p : alive) {
            if (def.map(d -> d.accepts(p.species())).orElse(true)) p.setFaction(Optional.of(winner));
            else refugees.add(p);
        }
        target.setFaction(Optional.of(winner));
        target.setLeader(Optional.empty());
        if (!refugees.isEmpty()) {
            for (Persona p : refugees) {
                sim.communities().moveOut(target, p.id());
                p.setHome(Optional.empty());
            }
            Settlement refuge = null;
            double best = Double.MAX_VALUE;
            Optional<Key> oldCiv = old.flatMap(sim.definitions()::faction).flatMap(FactionDef::civilization);
            for (Settlement s : sim.communities().settlements()) {
                if (s == target || s.abandoned() || !s.center().dimension().equals(target.center().dimension())) continue;
                Optional<Key> civ = civOf(s);
                if (!(s.faction().equals(old) || oldCiv.isPresent() && civ.equals(oldCiv))) continue;
                double d = s.center().horizontalDistance(target.center());
                if (d < best) { best = d; refuge = s; }
            }
            if (refuge != null) sim.caravans().sendMigrants(target, refuge, refugees, now);
        }
        sim.bus().publish(new DiplomacyEvents.Conquered(now, target.id(), old, winner, alive.size() - refugees.size(), refugees.size()));
        return true;
    }

    // ------------------------------------------------------------------ mudanças de estado

    private void set(Key a, Key b, DiplomaticStatus st, long now) {
        DiplomacyTable.Relation r = sim.diplomacy().get(a, b, sim.definitions());
        sim.diplomacy().set(a, b, st, r.score(), now);
        book.bond(a, b).changed = now;
    }

    /** {@code by} declara guerra a {@code against} por {@code motive}. Também usado pelo comando de administrador. */
    public void declare(Key by, Key against, Motive motive, long now) {
        if (by.equals(against)) return;
        DiplomacyTable.Relation r = sim.diplomacy().get(by, against, sim.definitions());
        if (r.status() == DiplomaticStatus.WAR) return;
        sim.diplomacy().set(by, against, DiplomaticStatus.WAR, Math.min(r.score(), -50f), now);
        RelationsBook.Bond b = book.bond(by, against);
        b.changed = now;
        b.warMotive = Optional.of(motive);
        b.warBy = Optional.of(by);
        b.wearyA = 0;
        b.wearyB = 0;
        sim.bus().publish(new SimEvents.WarDeclared(now, by, against));
        sim.bus().publish(new DiplomacyEvents.WarDeclared(now, by, against, motive));
    }

    /** Trégua (cansaço, ou comando). */
    public void truce(Key asker, Key other, String why, long now) {
        if (status(asker, other) != DiplomaticStatus.WAR) return;
        set(asker, other, DiplomaticStatus.TRUCE, now);
        RelationsBook.Bond b = book.bond(asker, other);
        b.tension *= 0.6f;
        sim.bus().publish(new DiplomacyEvents.TruceAgreed(now, asker, other, why));
    }

    /** Paz (fim da negociação, ou comando). */
    public void peace(Key a, Key b, long now) {
        set(a, b, DiplomaticStatus.NEUTRAL, now);
        RelationsBook.Bond bond = book.bond(a, b);
        bond.lastWarEnd = now;
        bond.tension = Math.min(bond.tension, 20);
        bond.wearyA = 0;
        bond.wearyB = 0;
        // As queixas da guerra ficam para trás; terra disputada continua.
        bond.grievances.removeIf(g -> g.motive() != Motive.TERRITORY);
        sim.bus().publish(new DiplomacyEvents.PeaceMade(now, a, b));
    }

    // ------------------------------------------------------------------ dia a dia

    public boolean slice(long now, Budget budget) {
        long day = SimTime.day(now);
        if (day == lastDay) return true;
        lastDay = day;
        day(now);
        return true;
    }

    /** Um dia de diplomacia para todos os pares de povos (testes e comando chamam direto). */
    public void day(long now) {
        Map<Key, List<Settlement>> byCiv = new LinkedHashMap<>();
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned()) continue;
            civOf(s).ifPresent(c -> byCiv.computeIfAbsent(c, k -> new ArrayList<>()).add(s));
        }
        territory(byCiv, now);
        List<Key> civs = new ArrayList<>(byCiv.keySet());
        // Pares com relação guardada mas um lado sumiu: a guerra acaba (não há com quem lutar).
        for (RelationsBook.Bond b : book.bonds()) {
            if ((!byCiv.containsKey(b.a) || !byCiv.containsKey(b.b)) && status(b.a, b.b) == DiplomaticStatus.WAR) peace(b.a, b.b, now);
        }
        for (int i = 0; i < civs.size(); i++) {
            for (int j = i + 1; j < civs.size(); j++) pair(civs.get(i), civs.get(j), byCiv, now);
        }
        warCost(byCiv, now);
    }

    /** Terras que se encostam: vilas de povos diferentes perto demais geram tensão todo dia. */
    private void territory(Map<Key, List<Settlement>> byCiv, long now) {
        List<Key> civs = new ArrayList<>(byCiv.keySet());
        for (int i = 0; i < civs.size(); i++) {
            for (int j = i + 1; j < civs.size(); j++) {
                float w = 0;
                for (Settlement x : byCiv.get(civs.get(i))) {
                    for (Settlement y : byCiv.get(civs.get(j))) {
                        if (!x.center().dimension().equals(y.center().dimension())) continue;
                        double reach = x.radius() + y.radius() + 16, d = x.center().horizontalDistance(y.center());
                        // Quanto mais as terras se sobrepõem, mais a briga: de 2 (só encostam) a 10 por dia.
                        if (d < reach) w += 2f + 8f * (float) ((reach - d) / reach);
                    }
                }
                if (w <= 0) continue;
                Key a = civs.get(i), b = civs.get(j);
                if (status(a, b) == DiplomaticStatus.ALLIED) continue;
                w = Math.min(10, w);
                // A queixa de território é renovada, não empilhada: troca a antiga pela nova.
                RelationsBook.Bond bond = book.bond(a, b);
                bond.grievances.removeIf(g -> g.motive() == Motive.TERRITORY);
                bond.grievances.add(new RelationsBook.Grievance(a, b, Motive.TERRITORY, w * 4, now));
                bond.grievances.add(new RelationsBook.Grievance(b, a, Motive.TERRITORY, w * 4, now));
                bond.tension = Math.min(100, bond.tension + w);
            }
        }
    }

    private void pair(Key a, Key b, Map<Key, List<Settlement>> byCiv, long now) {
        RelationsBook.Bond bond = book.bond(a, b);
        DiplomacyTable.Relation r = sim.diplomacy().get(a, b, sim.definitions());
        DiplomaticStatus st = r.status();
        long days = (now - bond.changed) / SimTime.TICKS_PER_DAY;
        bond.grievances.removeIf(g -> now - g.tick() > GRIEVANCE_DAYS * SimTime.TICKS_PER_DAY);
        Random random = new Random(sim.data().seed() ^ a.hashCode() * 31L ^ b.hashCode() ^ SimTime.day(now) * 0x9E3779B97F4A7C15L);
        switch (st) {
            case WAR -> {
                bond.tire(a, 1.5f);
                bond.tire(b, 1.5f);
                Key wearier = bond.wearyA >= bond.wearyB ? a : b;
                if (bond.weariness(wearier) >= config.truceWeariness()) truce(wearier, bond.other(wearier), "cansaço de guerra", now);
                else if (days >= config.maxWarDays()) truce(wearier, bond.other(wearier), "guerra longa demais", now);
            }
            case TRUCE -> {
                bond.tension = Math.max(0, bond.tension - 2);
                if (days >= config.truceDays()) {
                    // O mais cansado manda um emissário à capital do outro propor a paz; a negociação começa quando ele
                    // chega. Sem ninguém para mandar (ou depois de 3 dias sem conseguir), negociam assim mesmo.
                    Key asker = bond.wearyA >= bond.wearyB ? a : b;
                    // Se o povo cansado não tem quem mandar (só guerreiros), o outro manda.
                    if (!envoys.containsKey(pair(a, b)) && !sendEnvoy(asker, bond.other(asker), "paz", byCiv, now)
                            && !sendEnvoy(bond.other(asker), asker, "paz", byCiv, now)
                            || days >= config.truceDays() + 3) talks(a, b, now);
                }
            }
            case NEGOTIATING -> {
                bond.tension = Math.max(0, bond.tension - 2);
                if (days >= config.talkDays()) {
                    if (bond.tension < 50) peace(a, b, now);
                    else set(a, b, DiplomaticStatus.TRUCE, now); // ainda magoados: mais trégua
                }
            }
            default -> peaceTime(a, b, bond, r, st, days, byCiv, random, now);
        }
    }

    private void peaceTime(Key a, Key b, RelationsBook.Bond bond, DiplomacyTable.Relation r, DiplomaticStatus st, long days,
                           Map<Key, List<Settlement>> byCiv, Random random, long now) {
        bond.tension = Math.max(0, bond.tension - 1.5f);
        // Inimigo em comum aproxima; aliado do inimigo afasta.
        for (Key c : byCiv.keySet()) {
            if (c.equals(a) || c.equals(b)) continue;
            DiplomaticStatus ac = status(a, c), bc = status(b, c);
            if (ac == DiplomaticStatus.WAR && bc == DiplomaticStatus.WAR) {
                sim.diplomacy().set(a, b, st, r.score() + 1f, r.since());
                bond.tension = Math.max(0, bond.tension - 1);
            }
            if (ac == DiplomaticStatus.WAR && bc == DiplomaticStatus.ALLIED) grieve(a, b, Motive.ALLY_OF_ENEMY, 3, now);
            if (bc == DiplomaticStatus.WAR && ac == DiplomaticStatus.ALLIED) grieve(b, a, Motive.ALLY_OF_ENEMY, 3, now);
        }
        r = sim.diplomacy().get(a, b, sim.definitions());
        boolean baselineHostile = stance(a) == DiplomaticStatus.HOSTILE || stance(b) == DiplomaticStatus.HOSTILE;
        if (st == DiplomaticStatus.ALLIED && bond.tension >= 40) {
            set(a, b, DiplomaticStatus.NEUTRAL, now);
            sim.bus().publish(new DiplomacyEvents.AllianceBroken(now, a, b));
            return;
        }
        if (st == DiplomaticStatus.NEUTRAL && bond.tension >= TENSE) {
            set(a, b, DiplomaticStatus.HOSTILE, now);
            sim.bus().publish(new DiplomacyEvents.TensionRose(now, a, b, bond.tension));
            st = DiplomaticStatus.HOSTILE;
        } else if (st == DiplomaticStatus.HOSTILE && bond.tension < 10 && !baselineHostile) {
            set(a, b, DiplomaticStatus.NEUTRAL, now);
            sim.bus().publish(new DiplomacyEvents.TensionEased(now, a, b));
            return;
        }
        if (st == DiplomaticStatus.NEUTRAL && bond.tension < 5 && r.score() >= config.allianceScore() && days >= 5) {
            // Um emissário leva a proposta de aliança; sem ninguém para mandar, ela é feita por carta (na hora).
            if (!envoys.containsKey(pair(a, b)) && !sendEnvoy(a, b, "aliança", byCiv, now)) ally(a, b, now);
            return;
        }
        // Guerra: só com motivo, tensão alta, tempo de paz cumprido e, mesmo assim, raramente.
        float f = config.factor();
        if (f <= 0 || st == DiplomaticStatus.ALLIED) return;
        float threshold = config.warTension() / (float) Math.sqrt(f);
        if (bond.tension < threshold) return;
        long peaceDays = bond.lastWarEnd == Long.MIN_VALUE ? Long.MAX_VALUE : (now - bond.lastWarEnd) / SimTime.TICKS_PER_DAY;
        if (peaceDays < config.minPeaceDays() / f) return;
        for (Key by : List.of(a, b)) {
            Optional<RelationsBook.Grievance> g = bond.strongest(by);
            if (g.isEmpty() || g.get().weight() < CASUS_BELLI) continue;
            float chance = 0.08f * f * (0.5f + militarism(by, byCiv));
            if (random.nextFloat() >= chance) continue;
            declare(by, bond.other(by), g.get().motive(), now);
            return;
        }
    }

    // ------------------------------------------------------------------ emissários (4.2)

    private static String pair(Key a, Key b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /** A vila com mais gente do povo (a "capital"). */
    private Optional<Settlement> capital(Key civ, Map<Key, List<Settlement>> byCiv) {
        Settlement best = null;
        int bestN = -1;
        for (Settlement s : byCiv.getOrDefault(civ, List.of())) {
            int n = 0;
            for (UUID id : s.residentList()) if (sim.personas().get(id).filter(Persona::alive).isPresent()) n++;
            if (n > bestN) { bestN = n; best = s; }
        }
        return Optional.ofNullable(best);
    }

    private boolean sendEnvoy(Key from, Key to, String purpose, Map<Key, List<Settlement>> byCiv, long now) {
        Optional<Settlement> a = capital(from, byCiv), b = capital(to, byCiv);
        if (a.isEmpty() || b.isEmpty() || !a.get().center().dimension().equals(b.get().center().dimension())) return false;
        var c = sim.caravans().sendEnvoy(a.get(), b.get(), purpose, now);
        if (c.isEmpty()) return false;
        envoys.put(pair(from, to), c.get().id());
        envoyPair.put(c.get().id(), pair(from, to));
        return true;
    }

    /** O emissário chegou: a proposta é ouvida. */
    private void onEnvoy(CaravanEvents.EnvoyArrived e) {
        String pair = envoyPair.get(e.envoy());
        if (pair == null) return;
        Optional<Key> a = sim.communities().settlement(e.home()).flatMap(this::civOf);
        Optional<Key> b = sim.communities().settlement(e.dest()).flatMap(this::civOf);
        if (a.isEmpty() || b.isEmpty() || a.equals(b)) return;
        DiplomaticStatus st = status(a.get(), b.get());
        if (e.purpose().equals("paz") && st == DiplomaticStatus.TRUCE) talks(a.get(), b.get(), e.tick());
        else if (e.purpose().equals("aliança") && st == DiplomaticStatus.NEUTRAL && book.bond(a.get(), b.get()).tension < 10)
            ally(a.get(), b.get(), e.tick());
    }

    private void talks(Key a, Key b, long now) {
        set(a, b, DiplomaticStatus.NEGOTIATING, now);
        sim.bus().publish(new DiplomacyEvents.TalksStarted(now, a, b));
    }

    private void ally(Key a, Key b, long now) {
        set(a, b, DiplomaticStatus.ALLIED, now);
        sim.bus().publish(new DiplomacyEvents.AllianceMade(now, a, b));
    }

    /** Há um emissário deste par na estrada? */
    public boolean envoyOut(Key a, Key b) {
        return envoys.containsKey(pair(a, b));
    }

    private DiplomaticStatus stance(Key civ) {
        return sim.definitions().civilization(civ).map(CivilizationDef::strangerStance).orElse(DiplomaticStatus.NEUTRAL);
    }

    /** Militarismo médio das facções do povo que têm vila de pé. */
    private float militarism(Key civ, Map<Key, List<Settlement>> byCiv) {
        Set<Key> factions = new LinkedHashSet<>();
        for (Settlement s : byCiv.getOrDefault(civ, List.of())) s.faction().ifPresent(factions::add);
        if (factions.isEmpty()) return 0.5f;
        float m = 0;
        for (Key f : factions) m += sim.definitions().faction(f).map(FactionDef::values).orElse(FactionValues.DEFAULT).militarism();
        return m / factions.size();
    }

    /** Guerra custa: cada vila de um povo em guerra gasta comida e flechas a mais por dia. */
    private void warCost(Map<Key, List<Settlement>> byCiv, long now) {
        Key arrow = new Key("minecraft", "arrow");
        for (var e : byCiv.entrySet()) {
            boolean atWar = false;
            for (Key other : byCiv.keySet()) {
                if (!other.equals(e.getKey()) && status(e.getKey(), other) == DiplomaticStatus.WAR) atWar = true;
            }
            if (!atWar) continue;
            for (Settlement s : e.getValue()) {
                int alive = 0;
                for (UUID id : s.residentList()) if (sim.personas().get(id).filter(Persona::alive).isPresent()) alive++;
                int food = (alive + 3) / 4;
                for (int n = 0; n < food; n++) {
                    Key k = s.stockpile().best(sim.catalog()::nutrition);
                    if (k == null || sim.stockOut(s, k, 1, StockReason.CONSUMED, now) == 0) break;
                }
                sim.stockOut(s, arrow, Math.min(4, s.stockpile().count(arrow)), StockReason.CONSUMED, now);
            }
        }
    }
}
