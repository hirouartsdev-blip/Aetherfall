package dev.aetherfall.lwe.sim.justice;

import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.explore.ExplorationBook;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Justiça das vilas: quem fez mal à gente de um povoado (atacou, matou, roubou, quebrou) leva multa
 * em esmeraldas. O jogador pode pagar (em esmeraldas ou em bens, pechinchando), prometer ir buscar,
 * ou recusar. Pagou: a vila perdoa. Recusou (ou sumiu sem pagar): fica fora da lei ali, os guardas o
 * atacam quando o veem, e se a vila conhece a casa dele o líder manda dois guardas até lá cobrar.
 */
public final class JusticeService {
    public static final int MIN_FINE = 3, MAX_FINE = 64;
    /** Por morador atacado, por morte, por roubo, por destruição. */
    public static final int PER_ATTACK = 3, PER_KILL = 15, PER_THEFT = 5, PER_DAMAGE = 4;
    /** Prazo de quem promete ir buscar o dinheiro. */
    public static final long PROMISE_TICKS = SimTime.TICKS_PER_DAY;
    /** Cobrança sem resposta por este tempo conta como recusa. */
    public static final long ANSWER_TICKS = SimTime.TICKS_PER_DAY;
    /** Intervalo mínimo entre duas visitas de cobrança à mesma pessoa. */
    public static final long VISIT_GAP = 3 * SimTime.TICKS_PER_DAY;
    /** Quanto tempo os guardas esperam na porta. */
    public static final long WAIT_AT_DOOR = SimTime.TICKS_PER_DAY;
    /** Velocidade da viagem dos guardas (blocos por dia). */
    public static final double BLOCKS_PER_DAY = 1500;
    /** Até onde os guardas vão cobrar. */
    public static final double MAX_VISIT_DISTANCE = 3000;

    private final WorldSim sim;
    private final JusticeBook book;

    public JusticeService(WorldSim sim, JusticeBook book) {
        this.sim = sim;
        this.book = book;
    }

    public JusticeBook book() {
        return book;
    }

    /** O que a vila tem contra o jogador desde a última conta acertada. */
    public record Grievance(int amount, String reason) {}

    public Optional<Grievance> grievance(Settlement s, UUID player, long now) {
        Subject who = Subject.player(player);
        long since = book.settledUntil(s.id(), player);
        Set<UUID> attacked = new HashSet<>();
        Set<Long> kills = new HashSet<>(), thefts = new HashSet<>(), damage = new HashSet<>();
        boolean communityAttack = false;
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).filter(Persona::alive).orElse(null);
            if (p == null) continue;
            for (Episode e : p.mind().memory().about(who)) {
                if (e.tick() <= since || e.forgiven() >= 0.5f) continue;
                switch (e.deed()) {
                    // Quem só viu também guarda "atacou"; ferido de verdade é quem sentiu na pele.
                    case ATTACKED_ME -> {
                        if (e.closeness() == dev.aetherfall.lwe.sim.memory.Closeness.SELF) attacked.add(p.id());
                        else communityAttack = true;
                    }
                    case ATTACKED_COMMUNITY, THREATENED_ME -> communityAttack = true;
                    case KILLED_KIN -> kills.add(e.tick());
                    case STOLE_FROM_ME, STOLE_FROM_COMMUNITY -> thefts.add(e.tick());
                    case DESTROYED_PROPERTY -> damage.add(e.tick());
                    default -> { }
                }
            }
        }
        int amount = attacked.size() * PER_ATTACK + kills.size() * PER_KILL + thefts.size() * PER_THEFT
                + damage.size() * PER_DAMAGE + (communityAttack && attacked.isEmpty() ? PER_ATTACK : 0);
        if (amount == 0) return Optional.empty();
        List<String> why = new ArrayList<>();
        if (!kills.isEmpty()) why.add(kills.size() == 1 ? "tirou a vida de um dos nossos" : "tirou a vida de " + kills.size() + " dos nossos");
        if (!attacked.isEmpty()) why.add(attacked.size() == 1 ? "feriu um dos nossos" : "feriu " + attacked.size() + " dos nossos");
        if (communityAttack && attacked.isEmpty()) why.add("ameaçou nossa gente");
        if (!thefts.isEmpty()) why.add("roubou de nós");
        if (!damage.isEmpty()) why.add("destruiu o que é nosso");
        return Optional.of(new Grievance(Math.max(MIN_FINE, Math.min(MAX_FINE, amount)), String.join(" e ", why)));
    }

    /** Cobra a multa (ou devolve a que já está aberta). Vazio se a vila não tem nada contra o jogador. */
    public Optional<Fine> demand(Settlement s, UUID player, String playerName, long now) {
        Optional<Fine> open = book.open(s.id(), player);
        if (open.isPresent()) return open;
        Optional<Grievance> g = grievance(s, player, now);
        if (g.isEmpty()) return Optional.empty();
        Fine f = new Fine(UUID.randomUUID(), book.nextNumber(), s.id(), player, playerName, g.get().amount(), g.get().reason(), now);
        book.add(f);
        return Optional.of(f);
    }

    /**
     * Paga parte ou tudo, em valor de esmeraldas (quem chama já tirou os itens do jogador e pôs no
     * estoque). Devolve true se a multa ficou quitada.
     */
    public boolean pay(Fine f, float value, long now) {
        if (!f.state().open() || value <= 0) return false;
        f.addPaid(value);
        if (f.remaining() > 0) return false;
        f.setState(Fine.State.PAID);
        f.setClosed(now);
        book.settle(f.settlement(), f.player(), now);
        forgive(f, now);
        book.visit(f.id()).ifPresent(v -> book.putVisit(v.with(JusticeBook.Visit.Phase.RETURNING, now)));
        sim.communities().settlement(f.settlement()).ifPresent(s -> sim.chronicle().record(NewsKind.PLAYER, s.id(),
                name(f) + " pagou a multa de " + f.amount() + " esmeraldas a " + s.name() + ", e a vila o perdoou.", 1, now));
        return true;
    }

    /** A dívida paga apaga quase todo o rancor (não a memória: lembram, mas perdoaram). */
    private void forgive(Fine f, long now) {
        Subject who = Subject.player(f.player());
        Settlement s = sim.communities().settlement(f.settlement()).orElse(null);
        if (s == null) return;
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).filter(Persona::alive).orElse(null);
            if (p == null) continue;
            p.mind().memory().replaceAll(e -> e.actor().equals(who) && e.deed().isNegative() && e.tick() <= now,
                    e -> e.withForgiven(Episode.MAX_FORGIVEN));
            p.mind().invalidate(who);
        }
        sim.reputation().clearCache();
    }

    /**
     * Pechinchar: uma vez por multa, o guarda pode baixar o valor (um quarto) se for de bom coração.
     * Devolve true se baixou.
     */
    public boolean haggle(Fine f, Persona guard, long now) {
        if (!f.state().open() || f.haggled()) return false;
        float empathy = guard.personality().get(Trait.EMPATHY);
        SplittableRandom r = new SplittableRandom(f.id().getLeastSignificantBits() ^ guard.id().getMostSignificantBits());
        boolean ok = r.nextFloat() < 0.25f + 0.5f * empathy;
        if (ok) f.haggle((int) Math.ceil(f.amount() * 0.75));
        else f.haggle(f.amount());
        return ok;
    }

    /** O jogador promete ir buscar o dinheiro. */
    public void promise(Fine f, long now) {
        if (f.state() != Fine.State.DEMANDED && f.state() != Fine.State.PROMISED) return;
        f.setState(Fine.State.PROMISED);
        f.setDue(now + PROMISE_TICKS);
    }

    /** Quem recusou ainda pode, diante dos guardas na porta, voltar atrás e prometer. */
    public void reopen(Fine f) {
        if (f.state() == Fine.State.REFUSED) f.setState(Fine.State.DEMANDED);
    }

    /** Recusa (ou deixou vencer): fora da lei nesta vila. */
    public void refuse(Fine f, long now, String how) {
        if (!f.state().open() || f.state() == Fine.State.REFUSED) return;
        f.setState(Fine.State.REFUSED);
        f.setClosed(now);
        book.removeCitizen(f.settlement(), f.player()); // fora da lei não mora na vila
        sim.communities().settlement(f.settlement()).ifPresent(s -> sim.chronicle().record(NewsKind.PLAYER, s.id(),
                name(f) + " " + how + " a multa de " + s.name() + ". Os guardas têm ordem de prendê-lo.", 2, now));
    }

    /** Fora da lei nesta vila: os guardas atacam quando o veem. */
    public boolean outlaw(UUID settlement, UUID player) {
        return book.open(settlement, player).filter(f -> f.state() == Fine.State.REFUSED).isPresent();
    }

    private static String name(Fine f) {
        return f.playerName().isEmpty() ? "Um forasteiro" : f.playerName();
    }

    // ------------------------------------------------------------------ jogador morador (5.4)

    /**
     * O jogador pede para morar na vila (a camada do jogo confere que a cama dele fica dentro dela).
     * Recusa quem deve multa ou é malvisto. Devolve o motivo da recusa, ou vazio se virou morador.
     */
    public Optional<String> settle(Settlement s, UUID player, String name, long now) {
        if (book.open(s.id(), player).isPresent()) return Optional.of("Primeiro acerta tuas contas com " + s.name() + ".");
        if (grievance(s, player, now).isPresent()) return Optional.of("Depois do que fizeste? Não és bem-vindo para morar aqui.");
        var o = sim.reputation().community(s.id(), Subject.player(player), now);
        if (o.resentment() > 0.3f) return Optional.of("A gente daqui ainda guarda mágoa de ti.");
        if (book.citizen(s.id(), player)) return Optional.of("Já moras aqui, vizinho.");
        book.addCitizen(s.id(), player);
        sim.chronicle().record(NewsKind.PLAYER, s.id(), name + " veio morar em " + s.name() + ".", 1, now);
        return Optional.empty();
    }

    public boolean leave(Settlement s, UUID player, String name, long now) {
        if (!book.removeCitizen(s.id(), player)) return false;
        sim.chronicle().record(NewsKind.PLAYER, s.id(), name + " deixou de morar em " + s.name() + ".", 1, now);
        return true;
    }

    // ------------------------------------------------------------------ rodada

    public boolean slice(long now, Budget budget) {
        for (Fine f : new ArrayList<>(book.fines())) {
            if (f.state() == Fine.State.DEMANDED && now - f.created() > ANSWER_TICKS) refuse(f, now, "ignorou");
            else if (f.state() == Fine.State.PROMISED && now > f.due()) refuse(f, now, "prometeu e não pagou");
            if (f.state() == Fine.State.PAID && now - f.closed() > 10 * SimTime.TICKS_PER_DAY) book.remove(f.id());
            if (sim.communities().settlement(f.settlement()).isEmpty()) book.remove(f.id());
        }
        for (Fine f : new ArrayList<>(book.fines())) {
            if (f.state() == Fine.State.REFUSED && book.visit(f.id()).isEmpty()) planVisit(f, now);
        }
        for (JusticeBook.Visit v : new ArrayList<>(book.visits())) advance(v, now);
        return true;
    }

    /** Se a vila conhece a casa do jogador, manda dois guardas cobrar. */
    public Optional<JusticeBook.Visit> planVisit(Fine f, long now) {
        Optional<Long> last = book.lastVisit(f.settlement(), f.player());
        if (last.isPresent() && now - last.get() < VISIT_GAP) return Optional.empty();
        Settlement s = sim.communities().settlement(f.settlement()).orElse(null);
        if (s == null || s.abandoned()) return Optional.empty();
        Optional<ExplorationBook.Place> home = sim.exploration().book().placesOf(s.id()).stream()
                .filter(p -> p.owner().filter(f.player()::equals).isPresent()).reduce((a, b) -> b);
        if (home.isEmpty()) return Optional.empty();
        double d = s.center().horizontalDistance(home.get().at());
        if (d > MAX_VISIT_DISTANCE) return Optional.empty();
        List<UUID> guards = new ArrayList<>();
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).filter(Persona::alive).orElse(null);
            if (p == null || sim.isAway(id) || s.leader().filter(id::equals).isPresent()) continue;
            if (p.profession().filter(k -> k.path().equals("guard") || k.path().equals("soldier") || k.path().equals("champion")).isPresent()) {
                guards.add(id);
                if (guards.size() == 2) break;
            }
        }
        if (guards.size() < 2) return Optional.empty();
        long travel = (long) (d / BLOCKS_PER_DAY * SimTime.TICKS_PER_DAY);
        JusticeBook.Visit v = new JusticeBook.Visit(f.id(), s.id(), guards, home.get().at(), now, now + travel, 0,
                JusticeBook.Visit.Phase.GOING);
        book.startVisit(v, f.player());
        sim.chronicle().record(NewsKind.OTHER, s.id(), "Por ordem do líder, dois guardas saíram de " + s.name()
                + " para cobrar a multa de " + name(f) + ".", 1, now);
        return Optional.of(v);
    }

    private void advance(JusticeBook.Visit v, long now) {
        Settlement s = sim.communities().settlement(v.settlement()).orElse(null);
        switch (v.phase()) {
            case GOING -> {
                if (now < v.arrive()) return;
                // Chegaram: ficam esperando perto da porta (o lado do jogo mostra os corpos quando há jogador perto).
                Location at = doorstep(v, s);
                for (UUID g : v.guards()) sim.personas().get(g).filter(Persona::alive).ifPresent(p -> sim.movePersona(p, at));
                book.putVisit(v.with(JusticeBook.Visit.Phase.AT_DOOR, now + WAIT_AT_DOOR));
            }
            case AT_DOOR -> {
                if (now < v.leave()) return;
                Fine f = book.get(v.fine()).orElse(null);
                if (f != null && f.state().open() && s != null) {
                    sim.chronicle().record(NewsKind.OTHER, s.id(), "Os guardas de " + s.name() + " foram até a casa de "
                            + name(f) + ", mas não o encontraram.", 1, now);
                }
                book.putVisit(v.with(JusticeBook.Visit.Phase.RETURNING, now));
            }
            case RETURNING -> {
                double d = s == null ? 0 : s.center().horizontalDistance(v.target());
                if (now < v.leave() + (long) (d / BLOCKS_PER_DAY * SimTime.TICKS_PER_DAY)) return;
                book.endVisit(v.fine());
                if (s != null) for (UUID g : v.guards()) sim.personas().get(g).filter(Persona::alive).ifPresent(p -> sim.movePersona(p, s.center()));
            }
        }
    }

    /** Um ponto a uns 24 blocos da casa, do lado de onde os guardas vêm. */
    static Location doorstep(JusticeBook.Visit v, Settlement s) {
        Location t = v.target();
        if (s == null) return t;
        double dx = s.center().x() - t.x(), dz = s.center().z() - t.z();
        double len = Math.max(1, Math.hypot(dx, dz));
        double k = Math.min(24, len) / len;
        return new Location(t.dimension(), t.x() + dx * k, t.y(), t.z() + dz * k);
    }

    /** Os guardas terminaram a conversa na porta: voltam para casa. */
    public void sendHome(UUID fine, long now) {
        book.visit(fine).filter(v -> v.phase() != JusticeBook.Visit.Phase.RETURNING)
                .ifPresent(v -> book.putVisit(v.with(JusticeBook.Visit.Phase.RETURNING, now)));
    }

    public boolean away(UUID persona) {
        return book.visitOf(persona).filter(v -> v.phase() != JusticeBook.Visit.Phase.AT_DOOR).isPresent();
    }
}
