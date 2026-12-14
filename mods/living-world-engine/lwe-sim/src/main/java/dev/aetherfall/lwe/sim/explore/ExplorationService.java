package dev.aetherfall.lwe.sim.explore;

import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.leader.Agenda;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Expedições de exploração: dois moradores saem para ver o que há além das colinas e voltam dias
 * depois com notícia e, às vezes, algum recurso. Podem achar outro povoado (e trazer as notícias de
 * lá), ruínas, um veio de minério, um bom lugar para outra vila, ou a casa de um jogador, que o
 * povoado passa a lembrar. Às vezes alguém não volta.
 *
 * <p>Tudo em números: enquanto estão fora, os exploradores ficam "longe" (sem corpo na vila).
 */
public final class ExplorationService {
    /** Um ponto de referência do mundo que a camada do jogo conhece (casa de um jogador, por exemplo). */
    public record Landmark(String kind, String name, Location at, Optional<UUID> owner) {}

    /** Intervalo mínimo entre duas expedições do mesmo povoado. */
    public static final long GAP = 4 * SimTime.TICKS_PER_DAY;
    /** Distância da exploração (blocos), mínimo e máximo. */
    public static final int MIN_RANGE = 250, MAX_RANGE = 700;
    /** Raio em volta do destino em que os exploradores percebem coisas. */
    public static final int SIGHT = 300;
    /** Velocidade de viagem (blocos por dia de jogo, ida e volta, com paradas). */
    public static final double BLOCKS_PER_DAY = 900;
    /** Chance de alguém não voltar. */
    public static final float DEATH_CHANCE = 0.08f;

    private static final Key[] FINDS = {Key.of("minecraft", "raw_iron"), Key.of("minecraft", "coal"),
            Key.of("minecraft", "raw_copper"), Key.of("minecraft", "feather"), Key.of("minecraft", "leather"),
            Key.of("minecraft", "flint")};

    private final WorldSim sim;
    private final ExplorationBook book;
    private Supplier<List<Landmark>> landmarks = List::of;
    private int cursor;

    public ExplorationService(WorldSim sim, ExplorationBook book) {
        this.sim = sim;
        this.book = book;
    }

    public ExplorationBook book() {
        return book;
    }

    /** A camada do jogo diz quais pontos de referência existem (casas dos jogadores). */
    public void setLandmarks(Supplier<List<Landmark>> landmarks) {
        this.landmarks = landmarks;
    }

    public boolean away(UUID persona) {
        return book.tripOf(persona).isPresent();
    }

    public boolean slice(long now, Budget budget) {
        for (ExplorationBook.Trip t : book.trips()) if (t.back() <= now) finish(t, now);
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        while (cursor < all.size()) {
            if (!budget.hasTime()) return false;
            consider(all.get(cursor++), now);
        }
        cursor = 0;
        return true;
    }

    /** O povoado pensa em mandar exploradores. */
    public Optional<ExplorationBook.Trip> consider(Settlement s, long now) {
        if (s.abandoned() || s.tier().ordinal() < SettlementTier.HAMLET.ordinal()) return Optional.empty();
        if (book.tripFrom(s.id()).isPresent()) return Optional.empty();
        Optional<Long> last = book.lastFrom(s.id());
        if (last.isPresent() && now - last.get() < GAP) return Optional.empty();
        if (sim.reserveDays(s) < 2f) return Optional.empty();
        SplittableRandom random = new SplittableRandom(s.id().getMostSignificantBits() ^ SimTime.day(now) * 31);
        float chance = sim.leaders().agendaOf(s) == Agenda.EXPLORER ? 0.6f : 0.2f;
        if (random.nextFloat() > chance) return Optional.empty();
        return send(s, now, random);
    }

    /** Manda a expedição agora (sem sorteio). */
    public Optional<ExplorationBook.Trip> send(Settlement s, long now, SplittableRandom random) {
        List<Persona> free = new ArrayList<>();
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).filter(Persona::alive).orElse(null);
            if (p == null || sim.isAway(id) || s.leader().filter(id::equals).isPresent()) continue;
            if (p.profession().filter(k -> k.path().equals("guard")).isPresent()) continue;
            free.add(p);
        }
        if (free.size() < 4) return Optional.empty();
        free.sort((a, b) -> Boolean.compare(!isScout(a), !isScout(b)));
        List<UUID> members = List.of(free.get(0).id(), free.get(1).id());
        double angle = random.nextDouble() * Math.PI * 2;
        int dist = MIN_RANGE + random.nextInt(MAX_RANGE - MIN_RANGE);
        Location c = s.center();
        Location target = new Location(c.dimension(), c.x() + Math.cos(angle) * dist, c.y(), c.z() + Math.sin(angle) * dist);
        long back = now + (long) (2 * dist / BLOCKS_PER_DAY * SimTime.TICKS_PER_DAY);
        ExplorationBook.Trip t = new ExplorationBook.Trip(UUID.randomUUID(), s.id(), members, target, now, back);
        book.add(t);
        for (UUID m : members) sim.personas().get(m).ifPresent(p -> sim.movePersona(p, target));
        String names = free.get(0).name() + " e " + free.get(1).name();
        sim.chronicle().record(NewsKind.EXPEDITION, s.id(), names + " saíram de " + s.name() + " para explorar o "
                + direction(c, target) + ".", now);
        return Optional.of(t);
    }

    private static boolean isScout(Persona p) {
        return p.profession().filter(k -> k.path().equals("scout")).isPresent();
    }

    /** A expedição volta (ou parte dela) e conta o que viu. */
    public void finish(ExplorationBook.Trip t, long now) {
        book.remove(t.id());
        Settlement home = sim.communities().settlement(t.home()).orElse(null);
        SplittableRandom random = new SplittableRandom(t.id().getLeastSignificantBits() ^ now);
        List<Persona> back = new ArrayList<>();
        String lost = null;
        for (UUID m : t.members()) {
            Persona p = sim.personas().get(m).filter(Persona::alive).orElse(null);
            if (p == null) continue;
            if (random.nextFloat() < DEATH_CHANCE) {
                lost = p.name();
                sim.killPersona(p, now);
                continue;
            }
            back.add(p);
        }
        if (home == null) return;
        for (Persona p : back) sim.movePersona(p, home.center());
        String where = direction(home.center(), t.target());
        if (back.isEmpty()) {
            sim.chronicle().record(NewsKind.EXPEDITION, home.id(), "Os exploradores de " + home.name()
                    + " que foram para o " + where + " nunca voltaram.", 2, now);
            return;
        }
        String found = discover(home, t, random, now);
        String text = "Os exploradores de " + home.name() + " voltaram do " + where + ": " + found
                + (lost != null ? " " + lost + " não voltou." : "");
        sim.chronicle().record(NewsKind.DISCOVERY, home.id(), text, now);
    }

    private String discover(Settlement home, ExplorationBook.Trip t, SplittableRandom random, long now) {
        // 1) A casa de um jogador perto do caminho.
        for (Landmark l : landmarks.get()) {
            if (!l.at().dimension().equals(t.target().dimension())) continue;
            if (distanceToPath(home.center(), t.target(), l.at()) > SIGHT) continue;
            book.remember(home.id(), new ExplorationBook.Place(l.kind(), l.name(), l.at(), l.owner(), now));
            return "acharam " + l.name() + ", a " + Math.round(home.center().horizontalDistance(l.at())) + " blocos daqui.";
        }
        // 2) Outro povoado: trazem as notícias de lá.
        for (Settlement o : sim.communities().settlements()) {
            if (o.id().equals(home.id()) || o.abandoned()) continue;
            if (distanceToPath(home.center(), t.target(), o.center()) > SIGHT) continue;
            book.remember(home.id(), new ExplorationBook.Place("settlement", o.name(), o.center(), Optional.empty(), now));
            for (Map.Entry<Long, Long> k : sim.chronicle().book().knownBy(o.id()).entrySet()) {
                sim.chronicle().book().learn(home.id(), k.getKey(), now);
            }
            return "passaram por " + o.name() + " e trouxeram as notícias de lá.";
        }
        // 3) Algo do mundo.
        int roll = random.nextInt(4);
        switch (roll) {
            case 0 -> {
                book.remember(home.id(), new ExplorationBook.Place("ruins", "ruínas antigas", t.target(), Optional.empty(), now));
                return "acharam ruínas antigas.";
            }
            case 1 -> {
                Key ore = FINDS[random.nextInt(3)];
                int n = sim.stockIn(home, ore, 4 + random.nextInt(9), StockReason.GATHERED, now);
                book.remember(home.id(), new ExplorationBook.Place("ore", "um veio de minério", t.target(), Optional.empty(), now));
                return "acharam um veio de minério e trouxeram " + n + " pedaços.";
            }
            case 2 -> {
                book.remember(home.id(), new ExplorationBook.Place("land", "boas terras", t.target(), Optional.empty(), now));
                return "acharam boas terras para uma vila nova.";
            }
            default -> {
                Key thing = FINDS[3 + random.nextInt(3)];
                int n = sim.stockIn(home, thing, 3 + random.nextInt(6), StockReason.GATHERED, now);
                return "não acharam nada de especial, mas caçaram e trouxeram " + n + " itens.";
            }
        }
    }

    /** Distância de um ponto ao caminho reto casa→destino. */
    static double distanceToPath(Location a, Location b, Location p) {
        if (!a.dimension().equals(p.dimension())) return Double.POSITIVE_INFINITY;
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double len2 = dx * dx + dz * dz;
        double u = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((p.x() - a.x()) * dx + (p.z() - a.z()) * dz) / len2));
        double qx = a.x() + u * dx, qz = a.z() + u * dz;
        return Math.hypot(p.x() - qx, p.z() - qz);
    }

    /** "norte", "sudeste"... (no Minecraft, norte é z negativo). */
    public static String direction(Location from, Location to) {
        double dx = to.x() - from.x(), dz = to.z() - from.z();
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        if (deg < 0) deg += 360;
        String[] names = {"norte", "nordeste", "leste", "sudeste", "sul", "sudoeste", "oeste", "noroeste"};
        return names[(int) Math.round(deg / 45) % 8];
    }
}
