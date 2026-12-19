package dev.aetherfall.lwe.sim.goblin;

import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * As travessuras dos Goblins (plano do dono, doc 25, seção "Goblins"). Só regras; o lado do jogo diz quem está online
 * e onde, e faz os corpos andarem. Longe dos jogadores os Goblins andam em números, na velocidade de quem anda a pé
 * (nunca pulam até a casa).
 *
 * <ul>
 *   <li><b>Alvo único:</b> no máximo um jogador-alvo no servidor. Offline: pausa. O alvo nunca troca sozinho.</li>
 *   <li><b>Casa:</b> só pelas pistas ({@link HomeClues}). Sem confiança, sem festa.</li>
 *   <li><b>Festa:</b> batedor vai e volta, o grupo combina, vai a pé, um fica de porteiro, os outros entram.</li>
 * </ul>
 */
public final class PrankService {
    public static final Key GOBLIN = Key.lwe("goblin");

    /** Configuração (o lado do jogo lê da config do servidor). */
    public record Config(boolean enabled, boolean autoTarget, double autoTargetChancePerDay, double partyChancePerDay,
                         long partyCooldownTicks, long partyTicks, long prankTicks, int minMembers, int maxMembers,
                         int foodPerGoblin, double maxDistance, double walkBlocksPerSecond) {
        public static final Config DEFAULT = new Config(true, true, 0.05, 0.25, 3 * 24000L, 6000L, 600L, 3, 5, 1,
                320, 3.5);
    }

    /** O que o lado do jogo informa. */
    public interface World {
        boolean online(UUID player);

        /** Nome do jogador (para mensagens); vazio se desconhecido. */
        default String name(UUID player) { return ""; }
    }

    /** Tempo máximo de cada viagem antes de desistir (caminho impossível). */
    static final long TRIP_TIMEOUT = 2 * 24000L;
    /** O batedor olha a casa por este tempo. */
    static final long WATCH_TICKS = 600;
    /** O grupo combina na vila por este tempo. */
    static final long PLAN_TICKS = 400;
    /** Discussão de quem vira porteiro depois que o porteiro vai embora. */
    public static final long DOOR_ARGUE_TICKS = 300;
    /** Perto o bastante da casa para contar como "chegou". */
    static final double AT_HOUSE = 10;
    /** O batedor para a esta distância da casa (olha de longe). */
    static final double WATCH_DIST = 14;

    private final WorldSim sim;
    private final PrankBook book;
    private Config config = Config.DEFAULT;
    private long lastTick = -1;

    public PrankService(WorldSim sim, PrankBook book) {
        this.sim = sim;
        this.book = book;
    }

    public PrankBook book() { return book; }
    public Config config() { return config; }
    public void setConfig(Config c) { this.config = c; }

    // ------------------------------------------------------------------ pistas

    public void clue(UUID player, Location where, HomeClues.Kind kind, long now) {
        if (!config.enabled) return;
        book.clues(player).add(where, kind, now);
    }

    public Optional<HomeClues.Spot> home(UUID player, long now) {
        return book.cluesIfAny(player).flatMap(c -> c.home(now));
    }

    // ------------------------------------------------------------------ alvo

    /** Admin escolhe o alvo. Recusa se já houver outro (use {@link #clearTarget} antes). */
    public Result setTarget(UUID player, String name, boolean online, long now) {
        var cur = book.target;
        if (cur.isPresent() && !cur.get().player().equals(player))
            return Result.no("O alvo já é " + label(cur.get()) + ". Use /lwe goblins target clear antes.");
        book.target = Optional.of(new PrankBook.Target(player, name, PrankBook.Origin.ADMIN,
                online ? PrankBook.TargetState.ACTIVE : PrankBook.TargetState.PAUSED, now));
        return Result.ok("Alvo das travessuras dos Goblins: " + name);
    }

    /** Tira o alvo e encerra a festa dele (os Goblins voltam a pé). */
    public Result clearTarget(long now) {
        if (book.target.isEmpty()) return Result.no("Não há alvo.");
        String who = label(book.target.get());
        book.target = Optional.empty();
        book.party.ifPresent(p -> end(p, "o alvo foi retirado", now));
        return Result.ok("Alvo retirado (" + who + ").");
    }

    private static String label(PrankBook.Target t) {
        return t.name().isEmpty() ? t.player().toString() : t.name();
    }

    // ------------------------------------------------------------------ festa

    public record Result(boolean ok, String message) {
        static Result ok(String m) { return new Result(true, m); }
        static Result no(String m) { return new Result(false, m); }
    }

    /**
     * Começa uma festa (ou travessura) na casa do jogador. {@code skipScout}: o admin pediu agora (o grupo sai direto).
     * O jogador precisa ser o alvo (ou não haver alvo: ele vira o alvo, com origem ADMIN).
     */
    public Result start(UUID player, String name, boolean online, GoblinParty.Kind kind, boolean skipScout, long now) {
        if (!config.enabled) return Result.no("As travessuras dos Goblins estão desligadas na config.");
        if (book.party.isPresent()) return Result.no("Já existe uma festa: " + book.party.get() + ". Use /lwe goblins party stop.");
        if (!online) return Result.no(name + " está offline.");
        var t = book.target;
        if (t.isPresent() && !t.get().player().equals(player))
            return Result.no("O alvo é " + label(t.get()) + " (um alvo por servidor). Use /lwe goblins target clear antes.");
        var home = home(player, now);
        if (home.isEmpty()) return Result.no("Os Goblins ainda não sabem onde " + name + " mora (faltam pistas: cama, baús, bancadas, portas).");
        var plan = plan(home.get().anchor(), kind, now);
        if (plan.isEmpty()) return Result.no("Nenhuma vila Goblin com " + needed(kind) + " Goblins livres a até "
                + (int) config.maxDistance + " blocos da casa.");
        if (t.isEmpty()) book.target = Optional.of(new PrankBook.Target(player, name, PrankBook.Origin.ADMIN, PrankBook.TargetState.ACTIVE, now));
        GoblinParty p = launch(player, home.get().anchor(), plan.get(), kind, now);
        p.forced = skipScout;
        if (skipScout && kind == GoblinParty.Kind.PARTY) {
            plan(p, now); // pula o batedor: o grupo combina e sai
        }
        return Result.ok((kind == GoblinParty.Kind.PARTY ? "Festa Goblin" : "Travessura") + " a caminho da casa de " + name
                + " (" + p.members.size() + " Goblins de " + plan.get().home().name() + ").");
    }

    /** Encerra a festa: todos voltam a pé para a vila. */
    public Result stop(long now) {
        if (book.party.isEmpty()) return Result.no("Não há festa.");
        GoblinParty p = book.party.get();
        if (p.phase == GoblinParty.Phase.LEAVING) return Result.ok("Os Goblins já estão indo embora.");
        end(p, "parada por um administrador", now);
        return Result.ok("Festa encerrada: os Goblins voltam andando para a vila.");
    }

    private int needed(GoblinParty.Kind kind) {
        return kind == GoblinParty.Kind.PARTY ? config.minMembers : 1;
    }

    record Plan(Settlement home, List<Persona> members) {}

    /** A vila Goblin mais perto da casa, com Goblins livres o bastante. */
    Optional<Plan> plan(Location house, GoblinParty.Kind kind, long now) {
        Plan best = null;
        double bestD = Double.MAX_VALUE;
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned()) continue;
            double d = s.center().horizontalDistance(house);
            if (d > config.maxDistance || d >= bestD) continue;
            List<Persona> free = freeGoblins(s, now);
            int want = kind == GoblinParty.Kind.PARTY ? config.maxMembers : 2;
            if (free.size() < needed(kind)) continue;
            best = new Plan(s, free.subList(0, Math.min(want, free.size())));
            bestD = d;
        }
        return Optional.ofNullable(best);
    }

    /** Goblins adultos, em casa, que não lutam (festa é travessura, não ataque) e não estão ocupados com outra coisa. */
    List<Persona> freeGoblins(Settlement s, long now) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).orElse(null);
            if (p == null || !p.alive() || !p.species().equals(GOBLIN)) continue;
            if (sim.isAway(id) || sim.life().isChild(p, now)) continue;
            if (sim.professionOf(p).map(d -> d.armed()).orElse(false)) continue;
            if (p.health() < 0.5f) continue;
            if (s.leader().filter(id::equals).isPresent()) continue; // o chefe fica cuidando da vila
            out.add(p);
        }
        // Os mais sociáveis e curiosos primeiro (sempre a mesma ordem para o mesmo grupo).
        out.sort(Comparator.comparingDouble((Persona p) -> -(p.personality().get(Trait.SOCIABILITY) + p.personality().get(Trait.CURIOSITY)))
                .thenComparing(Persona::id));
        return out;
    }

    private GoblinParty launch(UUID player, Location house, Plan plan, GoblinParty.Kind kind, long now) {
        GoblinParty p = new GoblinParty(UUID.randomUUID(), kind, player, plan.home().id(), house, now);
        for (Persona m : plan.members()) p.members.add(m.id());
        // Batedor: o mais curioso.
        plan.members().stream().max(Comparator.comparingDouble((Persona m) -> m.personality().get(Trait.CURIOSITY)).thenComparing(Persona::id))
                .ifPresent(m -> p.scout = Optional.of(m.id()));
        book.party = Optional.of(p);
        return p;
    }

    /** O grupo combina na vila e cada um pega um pouco de comida do estoque (limite da festa, explícito). */
    private void plan(GoblinParty p, long now) {
        p.setPhase(GoblinParty.Phase.PLAN, now);
        Settlement home = sim.communities().settlement(p.settlement).orElse(null);
        p.foodLimit = 0;
        if (home == null || p.kind != GoblinParty.Kind.PARTY) return;
        for (UUID id : p.members) {
            Persona m = sim.personas().get(id).orElse(null);
            if (m == null) continue;
            for (int n = 0; n < config.foodPerGoblin; n++) {
                Key food = home.stockpile().best(sim.catalog()::nutrition);
                if (food == null || sim.catalog().nutrition(food) <= 0) break;
                if (m.inventory().add(food, 1) == 1) {
                    sim.stockOut(home, food, 1, StockReason.WITHDRAWN, now);
                    p.foodLimit++;
                }
            }
        }
    }

    // ------------------------------------------------------------------ passo

    /** Um passo (o lado do jogo chama a cada segundo). */
    public void tick(World world, long now) {
        long dt = lastTick < 0 ? 20 : Math.max(0, Math.min(200, now - lastTick));
        lastTick = now;
        if (!config.enabled) {
            book.party.ifPresent(p -> { if (p.phase != GoblinParty.Phase.LEAVING) end(p, "travessuras desligadas", now); });
        }
        // Alvo: online ou pausado. Nunca troca sozinho.
        book.target.ifPresent(t -> {
            var want = world.online(t.player()) ? PrankBook.TargetState.ACTIVE : PrankBook.TargetState.PAUSED;
            if (t.state() != want) book.target = Optional.of(t.withState(want));
        });
        if (config.enabled) {
            rollAutoTarget(world, now);
            rollParty(world, now);
        }
        book.party.ifPresent(p -> advance(p, world, now, dt));
    }

    private void rollAutoTarget(World world, long now) {
        if (!config.autoTarget || book.target.isPresent()) return;
        if (now - book.lastAutoRoll < 24000) return;
        book.lastAutoRoll = now;
        SplittableRandom r = new SplittableRandom(sim.data().seed() ^ now * 0x9E3779B97F4A7C15L);
        if (r.nextDouble() >= config.autoTargetChancePerDay) return;
        // Um jogador online com casa conhecida, perto de uma vila Goblin. O mesmo sorteio dá sempre o mesmo jogador.
        List<UUID> ok = new ArrayList<>();
        for (var e : book.clues.entrySet()) {
            if (!world.online(e.getKey())) continue;
            var h = e.getValue().home(now);
            if (h.isPresent() && plan(h.get().anchor(), GoblinParty.Kind.PARTY, now).isPresent()) ok.add(e.getKey());
        }
        if (ok.isEmpty()) return;
        ok.sort(Comparator.naturalOrder());
        UUID pick = ok.get(r.nextInt(ok.size()));
        book.target = Optional.of(new PrankBook.Target(pick, world.name(pick), PrankBook.Origin.AUTO, PrankBook.TargetState.ACTIVE, now));
    }

    private void rollParty(World world, long now) {
        var t = book.target.orElse(null);
        if (t == null || t.state() != PrankBook.TargetState.ACTIVE || book.party.isPresent()) return;
        if (now - book.lastPartyRoll < 24000) return;
        Long last = book.lastParty.get(t.player());
        if (last != null && now - last < config.partyCooldownTicks) return;
        book.lastPartyRoll = now;
        SplittableRandom r = new SplittableRandom(sim.data().seed() ^ now * 0xBF58476D1CE4E5B9L);
        if (r.nextDouble() >= config.partyChancePerDay) return;
        var home = home(t.player(), now);
        if (home.isEmpty()) return;
        // Às vezes só uma travessura na porta, em vez da festa inteira.
        var kind = r.nextDouble() < 0.3 ? GoblinParty.Kind.PRANK : GoblinParty.Kind.PARTY;
        plan(home.get().anchor(), kind, now).ifPresent(pl -> launch(t.player(), home.get().anchor(), pl, kind, now));
    }

    void advance(GoblinParty p, World world, long now, long dt) {
        // Quem morreu, sumiu ou foi chamado para outra coisa (guerra, mina) sai da festa.
        p.members.removeIf(id -> sim.personas().get(id).filter(Persona::alive).isEmpty() || sim.isAwayElsewhere(id));
        p.walkingHome.removeIf(id -> sim.personas().get(id).filter(Persona::alive).isEmpty());
        if (p.doorman.isPresent() && !p.members.contains(p.doorman.get())) p.doorman = Optional.empty();
        if (p.scout.isPresent() && !p.members.contains(p.scout.get())) p.scout = p.members.isEmpty() ? Optional.empty() : Optional.of(p.members.get(0));
        Settlement home = sim.communities().settlement(p.settlement).orElse(null);
        if (home == null) {
            finish(p, now);
            return;
        }
        // Quem saiu antes volta sozinho, a pé.
        for (UUID id : List.copyOf(p.walkingHome)) {
            if (walk(id, home.center(), dt) <= home.radius()) p.walkingHome.remove(id);
        }
        if (p.members.isEmpty()) {
            if (p.walkingHome.isEmpty()) finish(p, now);
            else if (p.phase != GoblinParty.Phase.LEAVING) end(p, "não sobrou ninguém", now);
            return;
        }
        boolean online = world.online(p.player);
        if (!online && p.phase != GoblinParty.Phase.LEAVING) {
            end(p, "o dono da casa saiu do servidor", now);
            return;
        }
        long in = now - p.phaseSince;
        switch (p.phase) {
            case SCOUT_OUT -> {
                UUID s = p.scout.orElse(p.members.get(0));
                Location watch = toward(p.house, home.center(), WATCH_DIST);
                if (walk(s, watch, dt) <= 4) p.setPhase(GoblinParty.Phase.SCOUT_WATCH, now);
                else if (in > TRIP_TIMEOUT) end(p, "o batedor não achou caminho", now);
            }
            case SCOUT_WATCH -> {
                if (in >= WATCH_TICKS) p.setPhase(GoblinParty.Phase.SCOUT_BACK, now);
            }
            case SCOUT_BACK -> {
                UUID s = p.scout.orElse(p.members.get(0));
                if (walk(s, home.center(), dt) <= Math.max(6, home.radius() * 0.5)) plan(p, now);
                else if (in > TRIP_TIMEOUT) end(p, "o batedor se perdeu", now);
            }
            case PLAN -> {
                // Todos se juntam no meio da vila.
                for (UUID id : p.members) walk(id, home.center(), dt);
                if (in >= PLAN_TICKS) p.setPhase(GoblinParty.Phase.MARCH, now);
            }
            case MARCH -> {
                int arrived = 0;
                Location at = arrival(p, home);
                for (UUID id : p.members) if (walk(id, at, dt) <= AT_HOUSE) arrived++;
                // Chegou a maioria: começa (os atrasados chegam andando).
                if (arrived * 2 >= p.members.size()) {
                    if (p.kind == GoblinParty.Kind.PARTY) {
                        p.setPhase(GoblinParty.Phase.PARTY, now);
                        if (p.members.size() >= 2) p.doorman = Optional.of(pickDoorman(p));
                    } else p.setPhase(GoblinParty.Phase.PRANK, now);
                } else if (in > TRIP_TIMEOUT) end(p, "não acharam caminho até a casa", now);
            }
            case PARTY -> {
                Location at = arrival(p, home);
                for (UUID id : p.members) walk(id, at, dt); // longe dos jogadores: ficam lá (em números)
                if (p.doorman.isEmpty() && p.doorVacantSince >= 0 && now - p.doorVacantSince >= DOOR_ARGUE_TICKS) {
                    // Discutiram: quem assume a porta agora (se sobrou gente para isso).
                    if (p.members.size() >= 2) p.doorman = Optional.of(pickDoorman(p));
                    p.doorVacantSince = -1;
                }
                if (in >= config.partyTicks) end(p, "a festa acabou", now);
            }
            case PRANK -> {
                if (in >= config.prankTicks) end(p, "travessura feita", now);
            }
            case LEAVING -> {
                boolean all = true;
                for (UUID id : p.members) if (walk(id, home.center(), dt) > home.radius()) all = false;
                if (all && p.walkingHome.isEmpty() || in > TRIP_TIMEOUT) finish(p, now);
            }
        }
    }

    /** Onde o grupo para quando anda em números: a porta (se já achada) ou uns blocos antes da casa, do lado da vila. */
    static Location arrival(GoblinParty p, Settlement home) {
        return p.doorstep().orElseGet(() -> toward(p.house, home.center(), 6));
    }

    /** O porteiro: o mais orgulhoso (leal e bravo), nunca o batedor se houver outro. */
    UUID pickDoorman(GoblinParty p) {
        return p.members.stream().map(id -> sim.personas().get(id).orElse(null)).filter(java.util.Objects::nonNull)
                .max(Comparator.comparingDouble((Persona m) -> m.personality().get(Trait.LOYALTY) + m.personality().get(Trait.AGGRESSION)
                        - (p.scout.filter(m.id()::equals).isPresent() && p.members.size() > 2 ? 1 : 0)).thenComparing(Persona::id))
                .map(Persona::id).orElse(p.members.get(0));
    }

    /**
     * Anda em números quem não tem corpo (quem tem corpo anda de verdade e a posição volta sozinha para a Persona).
     * Devolve a distância (no plano) que falta.
     */
    double walk(UUID id, Location to, long dt) {
        Persona m = sim.personas().get(id).orElse(null);
        if (m == null) return 0;
        Location at = m.location();
        if (!at.dimension().equals(to.dimension())) return Double.MAX_VALUE;
        double d = at.horizontalDistance(to);
        if (sim.isEmbodied(id) || d < 1) return d;
        double step = config.walkBlocksPerSecond * dt / 20.0;
        if (step >= d) {
            sim.movePersona(m, to);
            return 0;
        }
        double f = step / d;
        sim.movePersona(m, new Location(at.dimension(), at.x() + (to.x() - at.x()) * f, to.y(), at.z() + (to.z() - at.z()) * f));
        return d - step;
    }

    /** Ponto a {@code dist} blocos de {@code house}, do lado de {@code from}. */
    static Location toward(Location house, Location from, double dist) {
        double dx = from.x() - house.x(), dz = from.z() - house.z(), len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-3) return house;
        double f = Math.min(dist, len) / len;
        return new Location(house.dimension(), house.x() + dx * f, house.y(), house.z() + dz * f);
    }

    /** Todos voltam a pé para a vila. */
    public void end(GoblinParty p, String reason, long now) {
        if (p.phase == GoblinParty.Phase.LEAVING) return;
        p.endReason = reason;
        p.doorman = Optional.empty();
        p.setPhase(GoblinParty.Phase.LEAVING, now);
    }

    /** Chegaram em casa: devolvem as sobras de comida ao estoque e a festa sai do save. */
    private void finish(GoblinParty p, long now) {
        Settlement home = sim.communities().settlement(p.settlement).orElse(null);
        if (home != null) {
            int left = Math.max(0, p.foodLimit - p.foodEaten);
            List<UUID> all = new ArrayList<>(p.members);
            all.addAll(p.walkingHome);
            for (UUID id : all) {
                if (left <= 0) break;
                Persona m = sim.personas().get(id).orElse(null);
                if (m == null) continue;
                for (Key item : List.copyOf(m.inventory().items())) {
                    if (left <= 0 || sim.catalog().nutrition(item) <= 0) continue;
                    int n = Math.min(left, m.inventory().count(item));
                    int back = m.inventory().remove(item, n);
                    sim.stockIn(home, item, back, StockReason.RETURNED, now);
                    left -= back;
                }
            }
        }
        if (p.kind == GoblinParty.Kind.PARTY || p.phase == GoblinParty.Phase.LEAVING) book.lastParty.put(p.player, now);
        book.party = Optional.empty();
    }

    // ------------------------------------------------------------------ ganchos para o diálogo e o lado do jogo

    public Optional<GoblinParty> party() { return book.party; }

    /** Esta Persona está numa festa (ou voltando de uma)? */
    public boolean involved(UUID persona) {
        return book.party.filter(p -> p.involves(persona)).isPresent();
    }

    public Predicate<UUID> awayCheck() { return this::involved; }

    /**
     * O porteiro foi enganado (convite falso, chat do Diálogo) ou desistiu: sai da festa e volta a pé para a vila. Os
     * outros discutem quem assume a porta ({@link #DOOR_ARGUE_TICKS}).
     */
    public boolean doormanLeaves(UUID persona, long now) {
        GoblinParty p = book.party.orElse(null);
        if (p == null || p.doorman.filter(persona::equals).isEmpty()) return false;
        p.members.remove(persona);
        p.walkingHome.add(persona);
        p.doorman = Optional.empty();
        p.doorVacantSince = now;
        return true;
    }

    /** O porteiro deixa o dono entrar: sai da frente da porta por um tempo. */
    public boolean letIn(UUID player, long now, long ticks) {
        GoblinParty p = book.party.orElse(null);
        if (p == null || !p.player.equals(player) || p.doorman.isEmpty()) return false;
        p.asideUntil = now + ticks;
        return true;
    }

    /** Apaga a festa e o alvo na hora, sem caminhada de volta (testes e limpeza de admin). */
    public void forget() {
        book.party = Optional.empty();
        book.target = Optional.empty();
    }

    /** Algo deu errado lá na casa (jogador bateu num Goblin, ficaram presos): a festa acaba e eles vão embora. */
    public void interrupt(String reason, long now) {
        book.party.ifPresent(p -> end(p, reason, now));
    }
}
