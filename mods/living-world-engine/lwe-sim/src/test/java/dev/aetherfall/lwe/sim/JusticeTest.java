package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.explore.ExplorationService;
import dev.aetherfall.lwe.sim.justice.Fine;
import dev.aetherfall.lwe.sim.justice.JusticeBook;
import dev.aetherfall.lwe.sim.justice.JusticeService;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Multas: quem fez mal paga (e é perdoado), recusa (fora da lei) e recebe guardas em casa. */
class JusticeTest {
    static final UUID PLAYER = UUID.nameUUIDFromBytes("igor".getBytes());
    static final long DAY = SimTime.TICKS_PER_DAY;

    static List<Persona> people = new ArrayList<>();

    static WorldSim attackedVillage() {
        WorldSim w = world(51);
        Settlement s = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        people = new ArrayList<>();
        for (int i = 0; i < 4; i++) people.add(resident(w, s, "Morador " + i, VILLAGER));
        for (String n : List.of("Guarda A", "Guarda B")) {
            Persona g = resident(w, s, n, VILLAGER);
            g.setProfession(Optional.of(dev.aetherfall.lwe.sim.id.Key.lwe("guard")));
            people.add(g);
        }
        Subject who = Subject.player(PLAYER);
        w.remember(people.get(0), Episode.witnessed(Deed.ATTACKED_ME, who, Closeness.SELF, 100, s.center(), 1f), 100);
        w.remember(people.get(1), Episode.witnessed(Deed.ATTACKED_ME, who, Closeness.SELF, 100, s.center(), 1f), 100);
        w.remember(people.get(2), Episode.witnessed(Deed.ATTACKED_ME, who, Closeness.COMMUNITY, 100, s.center(), 1f), 100);
        return w;
    }

    static Settlement vale(WorldSim w) {
        return w.communities().settlements().iterator().next();
    }

    @Test
    void fineFromHarmAndPayingForgives() {
        WorldSim w = attackedVillage();
        Settlement s = vale(w);
        JusticeService j = w.justice();
        Fine f = j.demand(s, PLAYER, "Igor", 200).orElseThrow();
        assertEquals(2 * JusticeService.PER_ATTACK, f.amount(), "dois feridos (a terceira lembrança é de testemunha)");
        assertTrue(f.reason().contains("feriu 2"), f.reason());
        assertSame(f, j.demand(s, PLAYER, "Igor", 210).orElseThrow(), "uma multa por vez");
        Persona victim = people.get(0);
        float before = victim.mind().opinionOf(Subject.player(PLAYER), victim.personality(), 300).resentment();
        assertFalse(j.pay(f, 2, 300), "pagou só parte");
        assertEquals(4, f.remaining());
        assertTrue(j.pay(f, 4, 310));
        assertEquals(Fine.State.PAID, f.state());
        float after = victim.mind().opinionOf(Subject.player(PLAYER), victim.personality(), 320).resentment();
        assertTrue(after < before * 0.5f, "perdoou: " + before + " → " + after);
        assertTrue(j.demand(s, PLAYER, "Igor", 400).isEmpty(), "conta acertada: nada a cobrar");
        w.remember(people.get(3), Episode.witnessed(Deed.KILLED_KIN, Subject.player(PLAYER), Closeness.COMMUNITY, 500, s.center(), 1f), 500);
        assertEquals(JusticeService.PER_KILL, j.demand(s, PLAYER, "Igor", 600).orElseThrow().amount(), "só o que veio depois");
    }

    @Test
    void ignoringBecomesOutlawAndGuardsVisitKnownHouse() {
        WorldSim w = attackedVillage();
        Settlement s = vale(w);
        w.stockIn(s, dev.aetherfall.lwe.sim.id.Key.of("minecraft", "bread"), 100, dev.aetherfall.lwe.sim.economy.StockReason.ADMIN, 0);
        // A vila conhece a casa do jogador.
        var house = at(900, 0);
        w.exploration().setLandmarks(() -> List.of(new ExplorationService.Landmark("player_base", "a casa de Igor", house, Optional.of(PLAYER))));
        s.setTier(dev.aetherfall.lwe.sim.settlement.SettlementTier.HAMLET);
        var trip = w.exploration().send(s, 0, new SplittableRandom(3)).orElseThrow();
        w.exploration().setLandmarks(() -> List.of(new ExplorationService.Landmark("player_base", "a casa de Igor",
                at(trip.target().x() / 2, trip.target().z() / 2), Optional.of(PLAYER))));
        w.exploration().finish(trip, trip.back());

        JusticeService j = w.justice();
        Fine f = j.demand(s, PLAYER, "Igor", 200).orElseThrow();
        j.promise(f, 300);
        assertFalse(j.outlaw(s.id(), PLAYER));
        j.slice(300 + DAY + 1, null);
        assertEquals(Fine.State.REFUSED, f.state(), "prometeu e não pagou");
        assertTrue(j.outlaw(s.id(), PLAYER));
        JusticeBook.Visit v = j.book().visit(f.id()).orElseThrow(() -> new AssertionError("não mandou guardas"));
        assertEquals(2, v.guards().size());
        for (UUID g : v.guards()) assertTrue(w.isAway(g), "a caminho");
        j.slice(v.arrive(), null);
        v = j.book().visit(f.id()).orElseThrow();
        assertEquals(JusticeBook.Visit.Phase.AT_DOOR, v.phase());
        Persona g0 = w.personas().get(v.guards().get(0)).orElseThrow();
        assertTrue(g0.location().horizontalDistance(v.target()) < 30, "esperam perto da porta");
        assertFalse(w.isAway(g0.id()), "na porta têm corpo (se houver jogador perto)");
        assertTrue(j.pay(f, f.remaining(), v.arrive() + 100), "pagou aos guardas na porta");
        assertFalse(j.outlaw(s.id(), PLAYER));
        assertEquals(JusticeBook.Visit.Phase.RETURNING, j.book().visit(f.id()).orElseThrow().phase());
        j.slice(v.arrive() + 3 * DAY, null);
        assertTrue(j.book().visit(f.id()).isEmpty(), "voltaram");
        assertTrue(g0.location().horizontalDistance(s.center()) < 1);

        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldSim w2 = new WorldSim(definitions(), w.config(), WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(), new BudgetScheduler());
        assertEquals(Fine.State.PAID, w2.justice().book().byNumber(f.number()).orElseThrow().state());
    }

    @Test
    void haggleOnlyOnce() {
        WorldSim w = attackedVillage();
        Fine f = w.justice().demand(vale(w), PLAYER, "Igor", 200).orElseThrow();
        int before = f.amount();
        w.justice().haggle(f, people.get(4), 210);
        assertTrue(f.haggled());
        int after = f.amount();
        assertTrue(after <= before);
        assertFalse(w.justice().haggle(f, people.get(4), 220), "só uma vez");
        assertEquals(after, f.amount());
    }

    @Test
    void playerCanLiveInVillageOnlyWithCleanRecord() {
        WorldSim w = attackedVillage();
        Settlement s = vale(w);
        JusticeService j = w.justice();
        assertTrue(j.settle(s, PLAYER, "Igor", 200).isPresent(), "quem feriu gente não pode morar");
        Fine f = j.demand(s, PLAYER, "Igor", 210).orElseThrow();
        j.pay(f, f.remaining(), 220);
        assertTrue(j.settle(s, PLAYER, "Igor", 300).isEmpty(), "pagou: pode morar");
        assertTrue(j.book().citizen(s.id(), PLAYER));
        assertEquals(s.id(), j.book().homeOf(PLAYER).orElseThrow());
        w.remember(people.get(0), Episode.witnessed(Deed.ATTACKED_ME, Subject.player(PLAYER), Closeness.SELF, 400, s.center(), 1f), 400);
        Fine again = j.demand(s, PLAYER, "Igor", 410).orElseThrow();
        j.refuse(again, 420, "recusou");
        assertFalse(j.book().citizen(s.id(), PLAYER), "fora da lei perde a casa na vila");
    }
}
