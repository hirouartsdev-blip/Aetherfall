package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.life.LifeBook;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Vida das famílias (itens 2.2 e 2.4), uma vez por dia em cada vila, mais a hora de chegada de quem está de mudança.
 *
 * <ul>
 *   <li><b>Morte:</b> vira um túmulo no cemitério da vila (o lado do jogo põe a lápide quando ninguém está olhando) e a
 *   família e os amigos ficam de luto {@link #MOURNING_DAYS} dias (vão ao túmulo na folga).</li>
 *   <li><b>Casal:</b> dois adultos solteiros da mesma espécie passam a viver juntos; o casamento é festa na vila.</li>
 *   <li><b>Nascimento:</b> casal, cama sobrando e comida guardada: nasce uma criança. Ela cresce em
 *   {@link #GROW_DAYS} dias e então ganha profissão. Enquanto é criança não trabalha: brinca.</li>
 *   <li><b>Fome:</b> vila com menos de meio dia de comida perde um morador por dia para a vila amiga mais perto com
 *   cama e comida. Ele vai andando (com corpo perto de jogador, anda de verdade); chega depois do tempo do caminho.</li>
 *   <li><b>Refugiados:</b> vila que perde uma batalha em casa e fica com poucos moradores manda todos para a vila
 *   amiga mais perto.</li>
 *   <li><b>Feira e festa:</b> um dia por semana é dia de feira; casamento, nível novo e colheita farta marcam festa.
 *   Nesses dias quem não é guarda larga o trabalho às 15h e vai para a folga na praça.</li>
 * </ul>
 */
public final class LifeService {
    public static final int MOURNING_DAYS = 2;
    public static final int GROW_DAYS = 5;
    /** Chance por dia de um casal novo, quando há solteiros. */
    static final float COUPLE_CHANCE = 0.2f;
    /** Chance por dia de nascer uma criança, por casal, com cama e comida. */
    static final float BIRTH_CHANCE = 0.2f;
    /** Comida guardada (dias) abaixo da qual a vila começa a perder gente. */
    static final float HUNGRY_DAYS = 0.5f;
    /** Velocidade de quem está de mudança a pé (blocos por tick, ~2 blocos por segundo). */
    static final double WALK_SPEED = 0.1;
    /** Até onde alguém vai de mudança. */
    static final double MAX_TRAVEL = 2000;
    /** Vila que perdeu em casa e ficou com até isto de moradores vira refugiada. */
    static final int REFUGEE_BELOW = 3;
    /** Hora em que a festa ou a feira começa. */
    public static final int FESTIVE_HOUR = 15;

    private final WorldSim sim;
    private boolean enabled = true;

    LifeService(WorldSim sim) {
        this.sim = sim;
        sim.bus().subscribe(SimEvents.BattleFought.class, this::onBattle);
        sim.bus().subscribe(SimEvents.SettlementTierChanged.class, e -> {
            if (e.to().ordinal() > e.from().ordinal()) book().festival(e.settlement(), SimTime.day(e.tick()) + 1, "a vila cresceu");
        });
    }

    /** O caderno fica no save do mundo ({@link WorldData}). */
    public LifeBook book() { return sim.data().life; }
    public boolean enabled() { return enabled; }
    public void setEnabled(boolean v) { enabled = v; }

    // ------------------------------------------------------------------ morte

    /** Chamado antes de a Persona ser dada como morta (ainda sabe onde morava). */
    void died(Persona p, long now) {
        Optional<Settlement> home = sim.homeOf(p);
        if (home.isPresent()) {
            Settlement s = home.get();
            book().addGrave(p.id(), p.name(), p.species(), p.profession(), s.id(), now);
            long until = now + MOURNING_DAYS * SimTime.TICKS_PER_DAY;
            for (UUID m : mourners(p, s)) book().mourn(m, until);
            sim.bus().publish(new SimEvents.Funeral(now, s.id(), p.id(), p.name()));
        }
        book().forgetDead(p.id());
        book().forgetNative(p.id());
    }

    /** Quem chora: o par, pais e filhos, e dois amigos (os de nome mais parecido com o dele na roda da vila). */
    List<UUID> mourners(Persona dead, Settlement s) {
        List<UUID> out = new ArrayList<>();
        book().coupleOf(dead.id()).ifPresent(c -> out.add(c.other(dead.id())));
        book().parentsOf(dead.id()).ifPresent(pp -> { out.add(pp.a()); out.add(pp.b()); });
        out.addAll(book().childrenOf(dead.id()));
        List<UUID> others = new ArrayList<>(s.residentList());
        others.remove(dead.id());
        others.removeAll(out);
        others.sort(Comparator.comparingLong(o -> Long.rotateLeft(o.getLeastSignificantBits() ^ dead.id().getMostSignificantBits(), 13)));
        out.addAll(others.subList(0, Math.min(2, others.size())));
        return out;
    }

    public boolean mourning(UUID persona, long now) { return book().mourning(persona, now); }

    // ------------------------------------------------------------------ o dia da vila

    public void day(Settlement s, long now, SplittableRandom random) {
        if (!enabled) return;
        book().forgetOldMourning(now);
        growUp(s, now);
        if (s.abandoned()) return;
        sendFairMerchants(s, now);
        if (sim.reserveDays(s) < HUNGRY_DAYS) { hungerMigration(s, now); return; }
        pairUp(s, now, random);
        birth(s, now, random);
        if (sim.reserveDays(s) >= 2 * Math.max(1, s.tier().foodDays()) + 3 && random.nextFloat() < 0.1f)
            book().festival(s.id(), SimTime.day(now) + 1, "colheita farta");
    }

    private List<Persona> alive(Settlement s) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : s.residentList()) sim.personas().get(id).filter(Persona::alive).ifPresent(out::add);
        return out;
    }

    public boolean isChild(Persona p, long now) {
        return book().parentsOf(p.id()).isPresent() && now - p.bornTick() < GROW_DAYS * SimTime.TICKS_PER_DAY;
    }

    private void pairUp(Settlement s, long now, SplittableRandom random) {
        if (random.nextFloat() >= COUPLE_CHANCE) return;
        List<Persona> single = alive(s).stream()
                .filter(p -> !isChild(p, now) && book().coupleOf(p.id()).isEmpty() && !book().mourning(p.id(), now)
                        && !sim.isAway(p.id()))
                .toList();
        for (int i = 0; i < single.size(); i++) {
            for (int j = i + 1; j < single.size(); j++) {
                Persona a = single.get(i), b = single.get(j);
                if (!a.species().equals(b.species())) continue;
                // Irmãos não casam.
                var pa = book().parentsOf(a.id());
                var pb = book().parentsOf(b.id());
                if (pa.isPresent() && pb.isPresent() && pa.get().a().equals(pb.get().a())) continue;
                book().marry(a.id(), b.id(), now);
                book().festival(s.id(), SimTime.day(now) + 1, "casamento de " + a.name() + " e " + b.name());
                sim.bus().publish(new SimEvents.Married(now, s.id(), a.id(), b.id()));
                return;
            }
        }
    }

    private void birth(Settlement s, long now, SplittableRandom random) {
        List<Persona> people = alive(s);
        if (people.size() >= s.tier().maxResidents()) return;
        if (sim.villages().beds(s) <= people.size()) return;
        if (sim.reserveDays(s) < Math.max(1, s.tier().foodDays())) return;
        for (var c : book().couples()) {
            if (!s.residentList().contains(c.a()) || !s.residentList().contains(c.b())) continue;
            if (random.nextFloat() >= BIRTH_CHANCE) continue;
            Persona mother = sim.personas().get(c.a()).orElse(null);
            if (mother == null || !mother.alive()) continue;
            Optional<Persona> kid = sim.createPersona(childName(mother, random), mother.species(), s.faction(), s.center(), now);
            if (kid.isEmpty()) return;
            kid.get().setProfession(Optional.empty()); // criança não trabalha: a profissão vem quando crescer
            sim.moveIn(s, kid.get());
            book().addChild(kid.get().id(), c.a(), c.b());
            sim.bus().publish(new SimEvents.Born(now, s.id(), kid.get().id(), c.a(), c.b()));
            return; // no máximo uma criança por dia em cada vila
        }
    }

    private static final String[] SYLLABLES = {"li", "to", "mi", "pe", "nu", "ra", "zo", "bi", "ka", "lu"};

    private static String childName(Persona parent, SplittableRandom random) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 2; i++) b.append(SYLLABLES[random.nextInt(SYLLABLES.length)]);
        String first = Character.toUpperCase(b.charAt(0)) + b.substring(1);
        String family = parent.name().contains(" ") ? parent.name().substring(parent.name().lastIndexOf(' ') + 1) : parent.name();
        return first + " " + family;
    }

    /** A criança completou a idade: ganha a primeira profissão de quem não luta da espécie dela. */
    private void growUp(Settlement s, long now) {
        for (Persona p : alive(s)) {
            if (book().parentsOf(p.id()).isEmpty() || p.profession().isPresent() || isChild(p, now)) continue;
            sim.definitions().species(p.species()).flatMap(d -> d.professions().stream()
                    .filter(k -> sim.definitions().profession(k).map(x -> !x.armed()).orElse(false)).findFirst())
                    .ifPresent(k -> {
                        sim.assignProfession(p, k);
                        sim.bus().publish(new SimEvents.GrewUp(now, s.id(), p.id(), k));
                    });
        }
    }

    // ------------------------------------------------------------------ mudanças

    private void hungerMigration(Settlement s, long now) {
        List<Persona> people = alive(s);
        if (people.size() <= 1) return;
        // Vai quem não tem par nem filho pequeno primeiro; guardas ficam por último.
        people.sort(Comparator.comparing((Persona p) -> sim.professionOf(p).map(x -> x.armed()).orElse(false))
                .thenComparing(p -> book().coupleOf(p.id()).isPresent()));
        for (Persona p : people) {
            if (sim.isAway(p.id()) || isChild(p, now)) continue;
            Optional<Settlement> to = refuge(s, true);
            if (to.isEmpty()) return;
            leave(p, s, to.get(), now, "fome");
            return; // um por dia
        }
    }

    /** A vila amiga mais perto (mesma facção; senão a mesma civilização) com cama e, se pedido, comida. */
    Optional<Settlement> refuge(Settlement from, boolean needFood) {
        Settlement best = null;
        double bd = MAX_TRAVEL;
        for (Settlement o : sim.communities().settlements()) {
            if (o == from || o.abandoned() || !friendly(from, o)) continue;
            double d = from.center().horizontalDistance(o.center());
            if (d >= bd) continue;
            if (needFood && sim.reserveDays(o) < 2) continue;
            if (sim.villages().beds(o) <= alive(o).size() + incoming(o)) continue;
            bd = d;
            best = o;
        }
        return Optional.ofNullable(best);
    }

    private int incoming(Settlement o) {
        return (int) book().migrations().stream().filter(m -> m.to().equals(o.id())).count();
    }

    private boolean friendly(Settlement a, Settlement b) {
        if (a.faction().isEmpty() || b.faction().isEmpty()) return false;
        if (a.faction().equals(b.faction())) return true;
        var defs = sim.definitions();
        var ca = defs.faction(a.faction().get()).flatMap(f -> f.civilization());
        var cb = defs.faction(b.faction().get()).flatMap(f -> f.civilization());
        return ca.isPresent() && ca.equals(cb);
    }

    /** Sai de casa a pé. Até chegar, conta como fora (não trabalha nem dorme na vila velha). */
    void leave(Persona p, Settlement from, Settlement to, long now, String why) {
        long travel = (long) Math.ceil(from.center().horizontalDistance(to.center()) / WALK_SPEED);
        sim.communities().moveOut(from, p.id());
        p.setHome(Optional.empty()); // no caminho não mora em lugar nenhum
        book().widow(p.id());
        book().migrate(new LifeBook.Migration(p.id(), from.id(), to.id(), now, now + travel, why));
        sim.bus().publish(new SimEvents.Migrated(now, from.id(), to.id(), p.id(), why));
    }

    /** De hora em hora: quem chegou ao destino vira morador de lá. */
    public void hour(long now) {
        for (var m : new ArrayList<>(book().migrations())) {
            if (m.arrives() > now) continue;
            Persona p = sim.personas().get(m.persona()).orElse(null);
            Settlement to = sim.communities().settlement(m.to()).orElse(null);
            book().arrived(m.persona());
            if (p == null || !p.alive()) continue;
            if (to == null || to.abandoned()) {
                // O destino acabou no caminho: volta para casa se ainda existir.
                sim.communities().settlement(m.from()).ifPresent(f -> sim.moveIn(f, p));
                continue;
            }
            // Sem corpo, aparece na vila nova; com corpo, ele mesmo andou até lá (ver RoutineStep).
            if (!sim.isEmbodied(p.id())) sim.movePersona(p, to.center());
            sim.moveIn(to, p);
            sim.bus().publish(new SimEvents.ResidentArrived(now, to.id(), p.id()));
        }
    }

    public boolean migrating(UUID persona) { return book().migrationOf(persona).isPresent(); }

    /** Para onde vai quem está de mudança (o corpo anda até lá). */
    public Optional<Location> destination(UUID persona) {
        return book().migrationOf(persona).flatMap(m -> sim.communities().settlement(m.to())).map(Settlement::center);
    }

    private void onBattle(SimEvents.BattleFought e) {
        if (!enabled || !e.attackersWon()) return;
        Settlement target = sim.communities().settlement(e.target()).orElse(null);
        if (target == null) return;
        // Vila conquistada (mudou para a facção de quem atacou): quem não fica vira refugiado pela diplomacia
        // (sessão da economia), não aqui, para ninguém sair duas vezes.
        var attacker = sim.communities().settlement(e.home()).flatMap(Settlement::faction);
        if (attacker.isPresent() && target.faction().equals(attacker)) return;
        List<Persona> left = alive(target);
        if (left.isEmpty() || left.size() > REFUGEE_BELOW) return;
        Optional<Settlement> to = refuge(target, false);
        if (to.isEmpty()) return;
        for (Persona p : left) if (!sim.isAway(p.id())) leave(p, target, to.get(), e.tick(), "refugiado");
    }

    // ------------------------------------------------------------------ feira e festa

    /** Até quando (hora do dia em ticks de jogo, 0 = 6h) o mercador fica na praça: 21h. */
    public static final long FAIR_END = 15_000;

    /**
     * Mercador para a feira (pedido do dono): a vila amiga mais perto manda uma caravana de comércio (o carroceiro e o
     * burro de carga) que chega antes das 15h, fica na praça até as 21h e volta. Uma por feira, no máximo. Sai no
     * mesmo dia se a viagem leva até 8 horas; se leva mais (até 30), sai na véspera. Sem nada útil para levar, não vem.
     */
    void sendFairMerchants(Settlement s, long now) {
        if (!sim.caravans().config().enabled()) return;
        long today = SimTime.day(now);
        for (long day = today; day <= today + 1; day++) {
            if (!marketDay(s, day * SimTime.TICKS_PER_DAY) || book().fairSent(s.id(), day)) continue;
            Settlement from = null;
            double bd = sim.caravans().config().range();
            for (Settlement o : sim.communities().settlements()) {
                if (o == s || o.abandoned() || !o.center().dimension().equals(s.center().dimension())) continue;
                if (!sim.caravans().friendly(o, s)) continue;
                double d = o.center().horizontalDistance(s.center());
                if (d < bd) { bd = d; from = o; }
            }
            if (from == null) continue;
            double hours = bd / Math.max(1, sim.caravans().config().speedPerHour());
            boolean go = day == today ? hours <= 8 : hours > 8 && hours <= 30;
            if (!go) continue;
            long fairDay = day;
            Settlement origin = from;
            sim.caravans().send(from, s, now).ifPresent(c -> {
                book().addFair(c.id(), s.id(), fairDay);
                sim.bus().publish(new SimEvents.FairMerchant(now, s.id(), origin.id(), c.id()));
            });
        }
    }

    /**
     * A caravana da feira já chegou e ainda é dia de feira: fica na praça (não volta). Chamado pela caravana a cada
     * passo; passado o fim da tarde, solta.
     */
    public boolean fairHold(dev.aetherfall.lwe.sim.caravan.Caravan c, long now) {
        if (c.phase() != dev.aetherfall.lwe.sim.caravan.Caravan.Phase.RETURN) return false;
        var f = book().fairOf(c.id());
        return f.isPresent() && now < f.get().day() * SimTime.TICKS_PER_DAY + FAIR_END && SimTime.day(now) >= f.get().day();
    }

    /** O mercador está na banca agora (já chegou e a feira não acabou)? Para o corpo ficar na praça. */
    public boolean atFair(dev.aetherfall.lwe.sim.caravan.Caravan c) {
        return c.phase() == dev.aetherfall.lwe.sim.caravan.Caravan.Phase.RETURN && book().fairOf(c.id()).isPresent()
                && holding.contains(c.id());
    }

    private final java.util.Set<UUID> holding = new java.util.HashSet<>();

    /** Guarda quem está na banca (para {@link #atFair}, que o corpo consulta sem saber a hora). */
    public boolean holdAndMark(dev.aetherfall.lwe.sim.caravan.Caravan c, long now) {
        boolean h = fairHold(c, now);
        if (h) holding.add(c.id()); else holding.remove(c.id());
        return h;
    }

    /** Dia de feira da vila: um por semana, cada vila no seu dia. */
    public boolean marketDay(Settlement s, long now) {
        return Math.floorMod(SimTime.day(now) + (s.id().getLeastSignificantBits() & 0xFF), 7) == 0;
    }

    public Optional<LifeBook.Festival> festival(Settlement s, long now) {
        return book().festivalOn(s.id(), SimTime.day(now));
    }

    /** Dia de festa ou feira, depois das 15h: quem não é guarda vai para a praça. */
    Activity adjust(Persona p, Activity base, int hour, long now) {
        if (!enabled) return base;
        Optional<Settlement> home = sim.homeOf(p);
        if (home.isEmpty()) return base;
        if (base == Activity.WORK && isChild(p, now)) return Activity.LEISURE; // criança não trabalha: brinca
        if (base != Activity.WORK || hour < FESTIVE_HOUR) return base;
        if (sim.professionOf(p).map(x -> x.armed()).orElse(false)) return base;
        Settlement s = home.get();
        return festival(s, now).isPresent() || marketDay(s, now) ? Activity.LEISURE : base;
    }

    /** Para o comando de admin e para a crônica: o que está acontecendo na vida da vila. */
    public List<String> describe(Settlement s, long now) {
        List<String> out = new ArrayList<>();
        long couples = book().couples().stream().filter(c -> s.residentList().contains(c.a())).count();
        long kids = alive(s).stream().filter(p -> isChild(p, now)).count();
        out.add(couples + " casais, " + kids + " crianças, " + book().gravesOf(s.id()).size() + " túmulos");
        festival(s, now).ifPresent(f -> out.add("hoje é festa: " + f.why()));
        if (marketDay(s, now)) out.add("hoje é dia de feira" + (book().fairSent(s.id(), SimTime.day(now)) ? " (mercador de fora vindo)" : ""));
        long leaving = book().migrations().stream().filter(m -> m.from().equals(s.id())).count();
        long coming = book().migrations().stream().filter(m -> m.to().equals(s.id())).count();
        if (leaving + coming > 0) out.add(leaving + " saindo de mudança, " + coming + " chegando");
        return out;
    }

    static Key key(String path) { return Key.lwe(path); }
}
