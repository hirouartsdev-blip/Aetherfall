package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.request.Request;
import dev.aetherfall.lwe.sim.request.RequestService;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Pedidos dos NPCs ao jogador: nascem da necessidade, pagam do estoque e deixam memória. */
class RequestTest {
    static final Key BREAD = Key.of("minecraft", "bread"), STONE = Key.of("minecraft", "stone");
    static final UUID PLAYER = UUID.nameUUIDFromBytes("jogador".getBytes());

    static WorldSim hungryVillage(List<Persona> people) {
        WorldSim w = world(11);
        w.setCatalog(ItemCatalog.of(Map.of(BREAD, 5)));
        Settlement s = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        for (String n : List.of("Ana", "Beto", "Caio")) people.add(resident(w, s, n, VILLAGER));
        w.stockIn(s, RequestService.EMERALD, 10, StockReason.ADMIN, 0);
        return w;
    }

    static Settlement vale(WorldSim w) {
        return w.communities().settlements().iterator().next();
    }

    @Test
    void hungryVillageAsksForFoodAndRemembersWhoHelped() {
        List<Persona> people = new java.util.ArrayList<>();
        WorldSim w = hungryVillage(people);
        Settlement s = vale(w);
        RequestService rs = w.requests();
        rs.review(s, 100);
        List<Request> active = rs.book().activeIn(s.id());
        assertEquals(1, active.size(), "sem comida guardada: pede comida");
        Request r = active.get(0);
        assertEquals(Request.Kind.FOOD, r.kind());
        assertEquals(1, r.reward().getOrDefault(RequestService.EMERALD, 0) > 0 ? 1 : 0, "oferece esmeraldas: " + r.reward());

        rs.review(s, 200);
        assertEquals(1, rs.book().activeIn(s.id()).size(), "não enche de pedidos");

        assertTrue(rs.accept(r, PLAYER, 300).isEmpty());
        assertEquals(0, rs.deliver(r, STONE, 10, 310), "pedra não é comida");
        int took = rs.deliver(r, BREAD, 100, 320);
        assertEquals(r.amount(), took, "aceita só o que falta");
        assertEquals(took, s.stockpile().count(BREAD), "foi para o estoque da vila");
        assertTrue(rs.ready(r));

        Map<Key, Integer> paid = rs.complete(r, "Igor", 400);
        assertFalse(paid.isEmpty());
        assertEquals(Request.State.DONE, r.state());
        Persona giver = w.personas().get(r.giver()).orElseThrow();
        Opinion o = giver.mind().opinionOf(Subject.player(PLAYER), giver.personality(), 500);
        assertTrue(o.gratitude() > 0.1f, "quem pediu ficou grato: " + o);
        assertTrue(w.chronicle().book().entries().stream().anyMatch(e -> e.kind() == NewsKind.PLAYER && e.text().contains("Igor")),
                "entrou na crônica");
        assertTrue(w.rumors().rumorCount() > 0, "vira boato que corre");
    }

    @Test
    void acceptedAndForgottenDisappointsTheGiver() {
        List<Persona> people = new java.util.ArrayList<>();
        WorldSim w = hungryVillage(people);
        Settlement s = vale(w);
        RequestService rs = w.requests();
        rs.review(s, 100);
        Request r = rs.book().activeIn(s.id()).get(0);
        rs.accept(r, PLAYER, 200);
        rs.review(s, 200 + RequestService.DEADLINE_TICKS + 1);
        assertEquals(Request.State.FAILED, r.state());
        Persona giver = w.personas().get(r.giver()).orElseThrow();
        Opinion o = giver.mind().opinionOf(Subject.player(PLAYER), giver.personality(), 200 + RequestService.DEADLINE_TICKS + 2);
        assertTrue(o.trust() < 0, "confiou e se decepcionou: " + o);
    }

    @Test
    void unacceptedOfferExpires() {
        List<Persona> people = new java.util.ArrayList<>();
        WorldSim w = hungryVillage(people);
        Settlement s = vale(w);
        w.requests().review(s, 100);
        Request r = w.requests().book().activeIn(s.id()).get(0);
        w.requests().review(s, 100 + RequestService.OFFER_TICKS + 1);
        assertEquals(Request.State.EXPIRED, r.state());
    }

    @Test
    void villageWithFoodAsksForMaterialItLacks() {
        List<Persona> people = new java.util.ArrayList<>();
        WorldSim w = hungryVillage(people);
        Settlement s = vale(w);
        w.stockIn(s, BREAD, 200, StockReason.ADMIN, 0);
        s.setTier(SettlementTier.HAMLET);
        w.requests().review(s, 100);
        Request r = w.requests().book().activeIn(s.id()).get(0);
        assertEquals(Request.Kind.BRING, r.kind());
        assertTrue(r.item().isPresent());
        assertTrue(SettlementTier.HAMLET.supplies().containsKey(r.item().get()), "pede algo da reserva do nível: " + r);
        assertTrue(w.requests().accept(r, PLAYER, 110).isEmpty());
        assertEquals(0, w.requests().deliver(r, STONE, 5, 120), "item errado não serve");
        assertEquals(r.amount(), w.requests().deliver(r, r.item().get(), 999, 130));
    }

    @Test
    void slayRequestCountsKillsAndLimitsPerPlayer() {
        List<Persona> people = new java.util.ArrayList<>();
        WorldSim w = hungryVillage(people);
        Settlement s = vale(w);
        RequestService rs = w.requests();
        Request r = rs.offerSlay(s, ZOMBIE, "zumbis", 3, at(10, 10), 50).orElseThrow();
        assertTrue(rs.offerSlay(s, ZOMBIE, "zumbis", 3, at(10, 10), 60).isEmpty(), "um pedido de monstros por vez");
        assertFalse(rs.killed(r, 70), "antes de aceitar não conta");
        rs.accept(r, PLAYER, 80);
        for (int i = 0; i < 3; i++) assertTrue(rs.killed(r, 90 + i));
        assertFalse(rs.killed(r, 100), "já acabou");
        assertTrue(rs.ready(r));
        rs.complete(r, "Igor", 110);
        assertEquals(Request.State.DONE, r.state());
    }

    @Test
    void requestsSurviveSave() {
        List<Persona> people = new java.util.ArrayList<>();
        WorldSim w = hungryVillage(people);
        Settlement s = vale(w);
        w.requests().review(s, 100);
        Request r = w.requests().book().activeIn(s.id()).get(0);
        w.requests().accept(r, PLAYER, 150);
        w.requests().deliver(r, BREAD, 2, 160);
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        WorldSim w2 = new WorldSim(definitions(), w.config(), back, new BudgetScheduler());
        Request again = w2.requests().book().byNumber(r.number()).orElseThrow();
        assertEquals(Request.State.ACCEPTED, again.state());
        assertEquals(2, again.progress());
        assertEquals(1, w2.requests().book().acceptedBy(PLAYER).size());
    }
}
