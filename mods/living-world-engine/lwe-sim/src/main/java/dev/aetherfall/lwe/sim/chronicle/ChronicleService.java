package dev.aetherfall.lwe.sim.chronicle;

import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.SimEvents;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Escreve a crônica e faz as notícias viajarem.
 *
 * <ul>
 *   <li><b>Observador:</b> a cada passada compara cada povoado com o que viu antes (nível, obras
 *       prontas, líder, ruína, facção) e registra o que mudou. Assim não precisa de gancho em
 *       cada canto do código.</li>
 *   <li><b>Eventos:</b> escuta batalhas, fome, moradores novos, comerciantes e mineiros atacados.</li>
 *   <li><b>Viagem das notícias:</b> um povoado só fica sabendo de algo depois do tempo que um
 *       viajante levaria para trazer a notícia (distância ÷ velocidade, mais uma espera). Notícia
 *       pequena só chega aos vizinhos; notícia grande corre a região.</li>
 * </ul>
 *
 * <p>Outras partes do mod (as naves, por exemplo) registram acontecimentos com
 * {@link #record(NewsKind, UUID, String, long)}.
 */
public final class ChronicleService {
    /** Quantos blocos uma notícia anda por dia de jogo (viajantes, comerciantes, pastores...). */
    public static final double BLOCKS_PER_DAY = 1200;
    /** Espera mínima até alguém sair levando a notícia (um quarto de dia). */
    public static final long BASE_DELAY = SimTime.TICKS_PER_DAY / 4;
    /** Até onde chega uma notícia, pela importância (1, 2, 3). */
    public static final double[] REACH = {0, 700, 2000, 6000};
    /** Notícia de outra facção anda mais devagar (menos contato). */
    public static final double FOREIGN_SLOWDOWN = 1.5;
    /** Notícias mais velhas que isso não viajam mais. */
    public static final long MAX_TRAVEL_AGE = 40 * SimTime.TICKS_PER_DAY;
    /** Notícias mais velhas que isso não são contadas ao jogador. */
    public static final long MAX_TELL_AGE = 60 * SimTime.TICKS_PER_DAY;

    private final WorldSim sim;
    private final Chronicle book;
    private int spreadCursor;
    /** Moradores novos ainda não anunciados, por povoado (junta vários num anúncio só). */
    private final Map<UUID, List<UUID>> arrivals = new HashMap<>();
    /** Última notícia de fome por povoado (no máximo uma a cada dois dias). */
    private final Map<UUID, Long> lastFamine = new HashMap<>();

    public ChronicleService(WorldSim sim, Chronicle book) {
        this.sim = sim;
        this.book = book;
        sim.bus().subscribe(SimEvents.ResidentArrived.class, e ->
                arrivals.computeIfAbsent(e.settlement(), k -> new ArrayList<>()).add(e.persona()));
        sim.bus().subscribe(SimEvents.Starved.class, e -> sim.personas().get(e.persona())
                .flatMap(Persona::home).flatMap(h -> sim.communities().settlement(h))
                .ifPresent(s -> famine(s, e.tick(), true)));
        sim.bus().subscribe(SimEvents.BattleFought.class, this::battle);
        sim.bus().subscribe(SimEvents.WarDeclared.class, e -> {
            String a = sim.definitions().civilization(e.a()).map(c -> c.name()).orElse(e.a().path());
            String b = sim.definitions().civilization(e.b()).map(c -> c.name()).orElse(e.b().path());
            recordForCivilizations(NewsKind.WAR, List.of(e.a(), e.b()), "Começou uma guerra entre " + a + " e " + b + ".",
                    e.tick());
        });
        sim.bus().subscribe(SimEvents.ExpeditionAmbushed.class, e -> sim.communities().settlement(e.home()).ifPresent(s ->
                record(NewsKind.MONSTERS, s.id(), e.held()
                        ? "Mineiros de " + s.name() + " foram atacados por monstros na mina e venceram."
                        : "Mineiros de " + s.name() + " fugiram de monstros na mina, largando metade da carga.", e.tick())));
        sim.bus().subscribe(SimEvents.TraderVisited.class, e -> {
            if (!book.newRoute(e.from(), e.settlement())) return;
            Optional<Settlement> to = sim.communities().settlement(e.settlement());
            Optional<Settlement> from = sim.communities().settlement(e.from());
            if (to.isEmpty() || from.isEmpty()) return;
            ChronicleEntry x = record(NewsKind.TRADE_ROUTE, to.get().id(),
                    "Comerciantes de " + from.get().name() + " começaram a vender em " + to.get().name() + ".", e.tick());
            book.learn(from.get().id(), x.id(), e.tick());
        });
    }

    public Chronicle book() {
        return book;
    }

    // ------------------------------------------------------------------ API para o resto do mod

    /** Registra um acontecimento num povoado, com a importância padrão do tipo. */
    public ChronicleEntry record(NewsKind kind, UUID settlement, String text, long now) {
        return record(kind, settlement, text, kind.importance(), now);
    }

    /** Registra um acontecimento num povoado. */
    public ChronicleEntry record(NewsKind kind, UUID settlement, String text, int importance, long now) {
        Optional<Settlement> s = sim.communities().settlement(settlement);
        return book.add(now, kind, Optional.of(settlement), s.flatMap(Settlement::faction), s.map(Settlement::center),
                text, importance);
    }

    /**
     * Registra um acontecimento num lugar sem povoado (uma nave caiu no mar, um dragão foi visto):
     * os povoados perto dele ficam sabendo primeiro, os outros depois.
     */
    public ChronicleEntry recordAt(NewsKind kind, Location where, Optional<Key> faction, String text, int importance, long now) {
        ChronicleEntry e = book.add(now, kind, Optional.empty(), faction, Optional.of(where), text, importance);
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned()) continue;
            double d = s.center().horizontalDistance(where);
            if (d <= s.radius() * 2.0) book.learn(s.id(), e.id(), now);
        }
        return e;
    }

    /** Notícia de civilizações inteiras (guerra, paz): todos os povoados delas sabem na hora. */
    public ChronicleEntry recordForCivilizations(NewsKind kind, List<Key> civilizations, String text, long now) {
        ChronicleEntry e = book.add(now, kind, Optional.empty(), Optional.empty(), Optional.empty(), text, kind.importance());
        for (Settlement s : sim.communities().settlements()) {
            Optional<Key> civ = s.faction().flatMap(f -> sim.definitions().faction(f)).flatMap(FactionDef::civilization);
            if (civ.isPresent() && civilizations.contains(civ.get())) book.learn(s.id(), e.id(), now);
        }
        return e;
    }

    // ------------------------------------------------------------------ eventos

    private void battle(SimEvents.BattleFought e) {
        Optional<Settlement> target = sim.communities().settlement(e.target());
        Optional<Settlement> home = sim.communities().settlement(e.home());
        if (target.isEmpty()) return;
        String who = home.map(Settlement::name).orElse("um bando");
        String text;
        if (e.attackersWon()) {
            text = target.get().name() + " foi atacada por guerreiros de " + who + " e perdeu"
                    + (e.defendersDead() > 0 ? " " + e.defendersDead() + (e.defendersDead() == 1 ? " morador" : " moradores") : "")
                    + (e.loot() > 0 ? (e.defendersDead() > 0 ? " e" : "") + " parte do estoque" : "") + ".";
            if (e.defendersDead() == 0 && e.loot() == 0) text = target.get().name() + " foi atacada por guerreiros de " + who + ".";
        } else {
            text = target.get().name() + " resistiu a um ataque de " + who
                    + (e.attackersDead() > 0 ? "; " + e.attackersDead() + " atacantes morreram" : "") + ".";
        }
        ChronicleEntry x = record(NewsKind.ATTACKED, target.get().id(), text, 3, e.tick());
        home.ifPresent(h -> book.learn(h.id(), x.id(), e.tick()));
    }

    private void famine(Settlement s, long now, boolean deaths) {
        Long last = lastFamine.get(s.id());
        if (last != null && now - last < 2 * SimTime.TICKS_PER_DAY) return;
        lastFamine.put(s.id(), now);
        record(NewsKind.FAMINE, s.id(), deaths ? "A fome chegou a " + s.name() + ": morreu gente de fome."
                : "Falta comida em " + s.name() + ".", now);
    }

    // ------------------------------------------------------------------ observador

    /** Compara cada povoado com a última passada e registra o que mudou. */
    public void observe(long now) {
        if (!book.initialized()) {
            for (Settlement s : sim.communities().settlements()) book.seen().put(s.id(), snapshot(s, new Chronicle.Seen()));
            book.setInitialized(true);
            arrivals.clear();
            return;
        }
        Set<UUID> alive = new HashSet<>();
        for (Settlement s : new ArrayList<>(sim.communities().settlements())) {
            alive.add(s.id());
            Chronicle.Seen before = book.seen().get(s.id());
            if (before == null) {
                Chronicle.Seen now0 = snapshot(s, new Chronicle.Seen());
                book.seen().put(s.id(), now0);
                if (!s.abandoned()) {
                    String faction = s.faction().flatMap(f -> sim.definitions().faction(f)).map(FactionDef::name).orElse(null);
                    record(NewsKind.FOUNDED, s.id(), "Foi fundado o povoado " + s.name()
                            + (faction != null ? ", da " + faction : "") + ".", now);
                }
                continue;
            }
            observeChanges(s, before, now);
        }
        // Povoados que sumiram: esquece.
        for (UUID id : new ArrayList<>(book.seen().keySet())) if (!alive.contains(id)) book.forgetSettlement(id);
        // Moradores novos, juntos num anúncio.
        for (Map.Entry<UUID, List<UUID>> a : arrivals.entrySet()) {
            Optional<Settlement> s = sim.communities().settlement(a.getKey());
            if (s.isEmpty() || a.getValue().isEmpty()) continue;
            int n = a.getValue().size();
            String text = n == 1
                    ? sim.personas().get(a.getValue().get(0)).map(Persona::name).orElse("Alguém") + " veio morar em " + s.get().name() + "."
                    : n + " moradores novos chegaram a " + s.get().name() + ".";
            record(NewsKind.MIGRANTS, s.get().id(), text, n >= 4 ? 2 : 1, now);
        }
        arrivals.clear();
    }

    private void observeChanges(Settlement s, Chronicle.Seen before, long now) {
        if (s.abandoned() != before.abandoned) {
            if (s.abandoned()) record(NewsKind.ABANDONED, s.id(), s.name() + " ficou vazia e virou ruína.", now);
            else {
                String faction = s.faction().flatMap(f -> sim.definitions().faction(f)).map(FactionDef::name).orElse("forasteiros");
                record(NewsKind.RESETTLED, s.id(), "As ruínas de " + s.name() + " foram ocupadas por gente da " + faction + ".", now);
            }
        } else if (!s.faction().equals(before.faction) && s.faction().isPresent() && before.faction.isPresent()) {
            String faction = sim.definitions().faction(s.faction().get()).map(FactionDef::name).orElse(s.faction().get().path());
            record(NewsKind.OTHER, s.id(), s.name() + " agora pertence à " + faction + ".", 3, now);
        }
        if (s.tier() != before.tier && !s.abandoned()) {
            boolean up = s.tier().ordinal() > before.tier.ordinal();
            record(up ? NewsKind.TIER_UP : NewsKind.TIER_DOWN, s.id(), up
                    ? s.name() + " cresceu e agora é " + article(s.tier().label()) + "."
                    : s.name() + " encolheu e voltou a ser " + article(s.tier().label()) + ".", now);
        }
        for (Building b : s.buildings()) {
            if (b.stage() != Building.Stage.DONE || before.built.contains(b.id())) continue;
            BuildingFunction f = sim.blueprints().plan(b.plan()).map(p -> p.def().function()).orElse(null);
            record(NewsKind.BUILT, s.id(), builtSentence(f, s.name()), now);
        }
        if (!before.leader.equals(s.leader())) {
            before.leader.flatMap(sim.personas()::get).filter(p -> !p.alive()).ifPresent(p ->
                    record(NewsKind.LEADER_DIED, s.id(), p.name() + ", líder de " + s.name() + ", morreu.", now));
            s.leader().flatMap(sim.personas()::get).ifPresent(p ->
                    record(NewsKind.NEW_LEADER, s.id(), p.name() + " agora lidera " + s.name() + ".", now));
        }
        if (!s.abandoned() && !s.residents().isEmpty() && sim.reserveDays(s) < 0.5f) famine(s, now, false);
        snapshot(s, before);
    }

    private static Chronicle.Seen snapshot(Settlement s, Chronicle.Seen into) {
        into.tier = s.tier();
        into.abandoned = s.abandoned();
        into.leader = s.leader();
        into.faction = s.faction();
        into.built.clear();
        for (Building b : s.buildings()) if (b.stage() == Building.Stage.DONE) into.built.add(b.id());
        return into;
    }

    private static String article(String label) {
        String l = label.toLowerCase(java.util.Locale.ROOT);
        return (l.endsWith("a") || l.equals("capital") || l.equals("cidade") ? "uma " : "um ") + l;
    }

    /** "Uma casa nova ficou pronta em X", "Um depósito novo ficou pronto em X". */
    static String builtSentence(BuildingFunction f, String place) {
        String noun;
        boolean fem;
        if (f == null) { noun = "construção"; fem = true; }
        else switch (f) {
            case HOUSING -> { noun = "casa"; fem = true; }
            case STORAGE -> { noun = "depósito"; fem = false; }
            case WORKSHOP -> { noun = "oficina"; fem = true; }
            case FARM -> { noun = "lavoura"; fem = true; }
            case PEN -> { noun = "cercado"; fem = false; }
            case WATCHTOWER -> { noun = "torre de vigia"; fem = true; }
            case BARRACKS -> { noun = "quartel"; fem = false; }
            case PRISON -> { noun = "prisão"; fem = true; }
            case MARKET -> { noun = "mercado"; fem = false; }
            case TEMPLE -> { noun = "templo"; fem = false; }
            case LIBRARY -> { noun = "biblioteca"; fem = true; }
            case WELL -> { noun = "poço"; fem = false; }
            default -> { noun = "construção"; fem = true; }
        }
        return (fem ? "Uma nova " : "Um novo ") + noun + (fem ? " ficou pronta em " : " ficou pronto em ") + place + ".";
    }

    // ------------------------------------------------------------------ viagem das notícias

    /** Uma passada de viagem de notícias, fatiada pelo orçamento. */
    public boolean slice(long now, Budget budget) {
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        if (spreadCursor == 0) observe(now);
        while (spreadCursor < all.size()) {
            if (!budget.hasTime()) return false;
            spreadTo(all.get(spreadCursor++), all, now);
        }
        spreadCursor = 0;
        return true;
    }

    /** Faz chegar a todos os povoados as notícias que já deu tempo de chegar. */
    public int spread(long now) {
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        int n = 0;
        for (Settlement s : all) n += spreadTo(s, all, now);
        return n;
    }

    private int spreadTo(Settlement to, List<Settlement> all, long now) {
        if (to.abandoned()) return 0;
        int learned = 0;
        for (ChronicleEntry e : book.entries()) {
            if (now - e.tick() > MAX_TRAVEL_AGE || book.knows(to.id(), e.id())) continue;
            double reach = REACH[e.importance()];
            long best = Long.MAX_VALUE;
            // Fonte: o lugar do acontecimento (alguém que passou por lá) ou um povoado que já sabe.
            if (e.where().isPresent() && e.settlement().isEmpty()) {
                double d = to.center().horizontalDistance(e.where().get());
                if (d <= reach) best = Math.min(best, e.tick() + delay(d, false));
            }
            for (Settlement from : all) {
                if (from == to) continue;
                Optional<Long> at = book.learnedAt(from.id(), e.id());
                if (at.isEmpty()) continue;
                double d = from.center().horizontalDistance(to.center());
                if (Double.isInfinite(d) || d > reach) continue;
                boolean foreign = !from.faction().equals(to.faction());
                best = Math.min(best, at.get() + delay(d, foreign));
            }
            if (best <= now && book.learn(to.id(), e.id(), best)) learned++;
        }
        return learned;
    }

    static long delay(double distance, boolean foreign) {
        double days = distance / BLOCKS_PER_DAY * (foreign ? FOREIGN_SLOWDOWN : 1);
        return BASE_DELAY + (long) (days * SimTime.TICKS_PER_DAY);
    }

    // ------------------------------------------------------------------ contar ao jogador

    /** Uma notícia que um NPC pode contar, com quando o povoado dele ficou sabendo. */
    public record Telling(ChronicleEntry entry, long learned, boolean local) {}

    /**
     * Até {@code max} notícias que o povoado conhece e que ainda não foram contadas a esse jogador:
     * as mais importantes e recentes primeiro. Marca como contadas.
     */
    public List<Telling> tell(UUID settlement, UUID player, long now, int max) {
        List<Telling> pool = new ArrayList<>();
        for (Map.Entry<Long, Long> k : book.knownBy(settlement).entrySet()) {
            ChronicleEntry e = book.entry(k.getKey()).orElse(null);
            if (e == null || now - e.tick() > MAX_TELL_AGE || book.toldTo(player, e.id())) continue;
            pool.add(new Telling(e, k.getValue(), e.settlement().filter(settlement::equals).isPresent()));
        }
        pool.sort(Comparator.comparingDouble((Telling t) -> -score(t, now)));
        List<Telling> out = new ArrayList<>(pool.subList(0, Math.min(max, pool.size())));
        for (Telling t : out) book.markTold(player, t.entry().id());
        return out;
    }

    private static double score(Telling t, long now) {
        double age = SimTime.days(Math.max(0, now - t.learned()));
        return t.entry().importance() * Math.pow(0.5, age / 8.0) * (t.local() ? 0.8 : 1.2);
    }

    /** "hoje", "ontem", "há 3 dias". */
    public static String ago(long ticks) {
        long days = ticks / SimTime.TICKS_PER_DAY;
        if (days <= 0) return "hoje";
        if (days == 1) return "ontem";
        return "há " + days + " dias";
    }
}
