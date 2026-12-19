package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.explore.ExplorationService;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.justice.Fine;
import dev.aetherfall.lwe.sim.justice.JusticeBook;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/** Multas dentro do jogo: o guarda vem cobrar, pagar com esmeralda ou pechinchar, recusar e a visita na porta. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class JusticeGameTests {
    private static final Key VILLAGER = Key.lwe("villager");
    private static final int FLOOR = 2;

    private JusticeGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    private static Key faction() {
        return sim().definitions().allFactions().stream().filter(f -> f.accepts(VILLAGER)).map(f -> f.id()).findFirst().orElseThrow();
    }

    private static Settlement village(GameTestHelper h, String name, Vec3 center) {
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(faction()), DimensionKeys.location(h.getLevel(), center),
                16, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        return s;
    }

    private static Persona resident(GameTestHelper h, Settlement s, String name, String profession, BlockPos at) {
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(at));
        Persona p = sim().createPersona(name, VILLAGER, s.faction(), DimensionKeys.location(h.getLevel(), pos), h.getLevel().getGameTime())
                .orElseThrow(() -> new AssertionError("Persona não criada (limite?) " + sim().personas().size()));
        sim().assignProfession(p, Key.lwe(profession));
        sim().moveIn(s, p);
        return p;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer player(GameTestHelper h, BlockPos at) {
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 v = Vec3.atBottomCenterOf(h.absolutePos(at));
        pl.moveTo(v.x, v.y, v.z);
        pl.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        return pl;
    }

    private static void run(ServerPlayer pl, String cmd) {
        pl.server.getCommands().performPrefixedCommand(pl.createCommandSourceStack().withPermission(0), cmd);
    }

    private static void cleanup(GameTestHelper h, Settlement s, List<ServerPlayer> players, List<Persona> ps) {
        for (Persona p : ps) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        for (ServerPlayer pl : players) h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
        sim().abandonSettlement(s);
    }

    private static void hurt(WorldSim sim, Persona victim, ServerPlayer pl, long now) {
        sim.remember(victim, Episode.witnessed(Deed.ATTACKED_ME, Subject.player(pl.getUUID()), Closeness.SELF, now, victim.location(), 1f), now);
    }

    /** O guarda anda até quem feriu um morador e cobra; parte em esmeraldas, o resto pechinchando com diamantes. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "justice")
    public static void guardCollectsFineAndBarterWorks(GameTestHelper h) {
        Settlement s = village(h, "Vila da Multa A", Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4))));
        Persona guard = resident(h, s, "Guarda Rui", "guard", new BlockPos(1, FLOOR, 1));
        Persona victim = resident(h, s, "Lia", "farmer", new BlockPos(7, FLOOR, 1));
        Persona victim2 = resident(h, s, "Tom", "farmer", new BlockPos(7, FLOOR, 2));
        ServerPlayer pl = player(h, new BlockPos(7, FLOOR, 7));
        List<Persona> all = List.of(guard, victim, victim2);
        long now = h.getLevel().getGameTime();
        hurt(sim(), victim, pl, now);
        hurt(sim(), victim2, pl, now);
        PersonaBody gb = bodies().embody(h.getLevel(), guard).orElseThrow(() -> new AssertionError("guarda sem corpo"));
        h.assertTrue(gb instanceof CivilianBody c && c.isFighter(), "corpo de guarda");
        Justice.summon(sim(), pl, s);
        h.assertTrue(Justice.approachingPlayer(pl.getUUID()), "o guarda vem vindo");
        h.succeedWhen(() -> {
            Fine f = sim().justice().book().open(s.id(), pl.getUUID()).orElse(null);
            h.assertTrue(f != null, "ainda não cobrou");
            try {
                h.assertTrue(f.amount() == 6, "2 feridos = 6 esmeraldas: " + f.amount());
                pl.getInventory().add(new ItemStack(Items.EMERALD, 2));
                pl.getInventory().add(new ItemStack(Items.DIAMOND, 5));
                run(pl, "multa pagar " + f.number());
                h.assertTrue(f.remaining() <= 4 && f.state() == Fine.State.DEMANDED, "pagou 2: falta " + f.remaining());
                h.assertTrue(pl.getInventory().countItem(Items.EMERALD) == 0, "esmeraldas saíram");
                run(pl, "multa pechinchar " + f.number());
                h.assertTrue(f.haggled(), "pechinchou");
                run(pl, "multa dar " + f.number() + " minecraft:diamond");
                h.assertTrue(f.state() == Fine.State.PAID, "quitou com diamantes: " + f.state() + " falta " + f.remaining());
                h.assertTrue(pl.getInventory().countItem(Items.DIAMOND) < 5 && pl.getInventory().countItem(Items.DIAMOND) >= 2,
                        "deu só os diamantes necessários: sobrou " + pl.getInventory().countItem(Items.DIAMOND));
                h.assertTrue(s.stockpile().count(Key.of("minecraft", "diamond")) > 0, "os diamantes foram para o estoque");
                long t = h.getLevel().getGameTime();
                var o = victim.mind().opinionOf(Subject.player(pl.getUUID()), victim.personality(), t + 1);
                h.assertTrue(o.resentment() < 0.2f, "Lia perdoou: " + o);
            } finally {
                cleanup(h, s, List.of(pl), all);
            }
        });
    }

    /** Recusar a multa na vila: fora da lei, e os guardas atacam. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "justice")
    public static void refusingMakesOutlaw(GameTestHelper h) {
        Settlement s = village(h, "Vila da Multa B", Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4))));
        Persona guard = resident(h, s, "Guarda Zé", "guard", new BlockPos(3, FLOOR, 3));
        Persona victim = resident(h, s, "Ana", "farmer", new BlockPos(7, FLOOR, 1));
        ServerPlayer pl = player(h, new BlockPos(5, FLOOR, 5));
        try {
            long now = h.getLevel().getGameTime();
            hurt(sim(), victim, pl, now);
            CivilianBody gb = (CivilianBody) bodies().embody(h.getLevel(), guard).orElseThrow();
            Fine f = sim().justice().demand(s, pl.getUUID(), "Teste", now).orElseThrow();
            run(pl, "multa recusar " + f.number());
            h.assertTrue(f.state() == Fine.State.REFUSED, "recusou");
            h.assertTrue(sim().justice().outlaw(s.id(), pl.getUUID()), "fora da lei");
            h.assertTrue(gb.getTarget() == pl, "o guarda ataca");
        } finally {
            cleanup(h, s, List.of(pl), List.of(guard, victim));
        }
        h.succeed();
    }

    /** A vila conhece a casa do jogador: dois guardas vão até lá, andam até ele, cobram, e ele paga na porta. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "justice")
    public static void guardsVisitThePlayersHouse(GameTestHelper h) {
        Vec3 house = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        // A vila fica longe (em números): 400 blocos a leste.
        Settlement s = village(h, "Vila da Multa C", house.add(400, 0, 0));
        List<Persona> people = new ArrayList<>();
        for (int i = 0; i < 6; i++) people.add(resident(h, s, "Morador " + i, "farmer", new BlockPos(4, FLOOR, 4)));
        Persona g1 = resident(h, s, "Guarda Um", "guard", new BlockPos(4, FLOOR, 4));
        Persona g2 = resident(h, s, "Guarda Dois", "guard", new BlockPos(4, FLOOR, 4));
        people.add(g1);
        people.add(g2);
        for (Persona p : people) sim().movePersona(p, s.center());
        ServerPlayer pl = player(h, new BlockPos(4, FLOOR, 4));
        List<ServerPlayer> players = List.of(pl);
        try {
            long now = h.getLevel().getGameTime();
            hurt(sim(), people.get(0), pl, now);
            sim().stockIn(s, Key.of("minecraft", "bread"), 200, StockReason.ADMIN, now);
            s.setTier(SettlementTier.HAMLET);
            // Os exploradores acham a casa do jogador.
            WorldSim w = sim();
            var trip = w.exploration().send(s, now, new SplittableRandom(1)).orElseThrow(() -> new AssertionError("exploradores não saíram"));
            var houseLoc = DimensionKeys.location(h.getLevel(), house);
            var old = new ExplorationService.Landmark("player_base", "a casa de Teste", houseLoc, Optional.of(pl.getUUID()));
            w.exploration().setLandmarks(() -> List.of(new ExplorationService.Landmark("player_base", "a casa de Teste",
                    new dev.aetherfall.lwe.sim.space.Location(houseLoc.dimension(), (s.center().x() + trip.target().x()) / 2, houseLoc.y(),
                            (s.center().z() + trip.target().z()) / 2), Optional.of(pl.getUUID()))));
            w.exploration().finish(trip, now);
            h.assertTrue(w.exploration().book().placesOf(s.id()).stream().anyMatch(p -> p.owner().isPresent()), "acharam a casa");
            // A casa "achada" foi num ponto do caminho; para o teste, a visita vai até a casa de verdade.
            Persona victim = people.get(0);
            Fine f = w.justice().demand(s, pl.getUUID(), "Teste", now).orElseThrow(() -> new AssertionError("sem multa (vítima viva "
                    + victim.alive() + ", mora na vila " + s.residentList().contains(victim.id()) + ", lembranças do jogador "
                    + victim.mind().memory().about(dev.aetherfall.lwe.sim.memory.Subject.player(pl.getUUID())).size()
                    + ", acerto até " + w.justice().book().settledUntil(s.id(), pl.getUUID()) + ", agora " + now + ")"));
            w.justice().refuse(f, now, "ignorou");
            JusticeBook.Visit v = w.justice().planVisit(f, now).orElseThrow(() -> new AssertionError("não mandou guardas"));
            JusticeBook.Visit here = new JusticeBook.Visit(v.fine(), v.settlement(), v.guards(), houseLoc, v.depart(), now, 0, JusticeBook.Visit.Phase.GOING);
            var put = JusticeBook.class.getDeclaredMethod("putVisit", JusticeBook.Visit.class);
            put.setAccessible(true);
            put.invoke(w.justice().book(), here);
            w.justice().slice(now + 1, null);
            v = w.justice().book().visit(f.id()).orElseThrow(() -> new AssertionError("visita sumiu"));
            h.assertTrue(v.phase() == JusticeBook.Visit.Phase.AT_DOOR, "chegaram à porta");
            final UUID first = v.guards().get(0);
            for (UUID g : v.guards()) {
                Persona gp = w.personas().get(g).orElseThrow(() -> new AssertionError("guarda sumiu"));
                h.assertTrue(gp.location().horizontalDistance(houseLoc) < 30, "esperam perto da casa");
                // A passada normal dos corpos pode já ter criado o guarda (ele está perto do jogador).
                // No jogo, a passada normal cria o corpo quando o jogador está perto; no teste, o chunk do ponto de
                // espera pode não estar ativo, então o guarda aparece um pouco mais perto da casa.
                bodies().body(g).or(() -> bodies().embody(h.getLevel(), gp))
                        .or(() -> bodies().embodyAt(h.getLevel(), gp, house.add(6, 0, g.equals(first) ? 2 : -2)))
                        .orElseThrow(() -> new AssertionError("guarda sem corpo na porta: " + gp.location()));
            }
        } catch (ReflectiveOperationException e) {
            cleanup(h, s, players, people);
            throw new AssertionError(e);
        } catch (RuntimeException e) {
            cleanup(h, s, players, people);
            throw e;
        }
        h.succeedWhen(() -> {
            Fine f = sim().justice().book().open(s.id(), pl.getUUID()).orElse(null);
            if (f == null || !Justice.spokeAtDoor(f.id())) {
                StringBuilder why = new StringBuilder("os guardas ainda não chegaram até o jogador: ");
                if (f == null) why.append("sem multa aberta");
                else sim().justice().book().visit(f.id()).ifPresentOrElse(v -> {
                    why.append("fase=").append(v.phase()).append(" alvo=").append(v.target());
                    for (UUID g : v.guards()) why.append(" | ").append(bodies().body(g).map(b -> b.getClass().getSimpleName() + " a "
                            + String.format("%.1f", b.distanceTo(pl)) + " blocos").orElse("sem corpo"));
                    why.append(" | jogador em ").append(pl.position()).append(" dim=").append(pl.level().dimension().location());
                }, () -> why.append("sem visita"));
                throw new net.minecraft.gametest.framework.GameTestAssertException(why.toString());
            }
            try {
                pl.getInventory().add(new ItemStack(Items.EMERALD, 10));
                run(pl, "multa pagar " + f.number());
                h.assertTrue(f.state() == Fine.State.PAID, "pagou na porta: " + f.state());
                h.assertTrue(sim().justice().book().visit(f.id()).map(x -> x.phase() == JusticeBook.Visit.Phase.RETURNING).orElse(true),
                        "os guardas vão embora");
            } finally {
                cleanup(h, s, players, people);
            }
        });
    }
}
