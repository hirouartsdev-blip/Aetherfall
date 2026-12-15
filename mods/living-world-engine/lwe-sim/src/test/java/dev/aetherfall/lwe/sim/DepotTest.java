package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.economy.Prices;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.DepotService;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Depósito da vila: doar deixa grato quem viu; roubar visto gera rancor e aviso do guarda; roubo grande, perseguição. */
class DepotTest {
    static final Key BREAD = Key.of("minecraft", "bread"), IRON = Key.of("minecraft", "iron_ingot");
    static final UUID PLAYER = UUID.nameUUIDFromBytes("jogador".getBytes());

    static DepotService depot(WorldSim w) {
        return new DepotService(w, new Prices(List.of(), ItemCatalog.of(Map.of(BREAD, 5))));
    }

    @Test
    void giftSeenMakesWitnessesGrateful() {
        WorldSim w = world(1);
        Settlement s = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Persona a = resident(w, s, "Ana", VILLAGER);
        DepotService d = depot(w);
        assertEquals(20, d.put(s, BREAD, 20, 100));
        var out = d.settle(s, PLAYER, Map.of(BREAD, 20), List.of(a), false, s.center(), 100);
        assertTrue(out.seen());
        assertEquals(20, s.stockpile().count(BREAD));
        var o = a.mind().opinionOf(Subject.player(PLAYER), a.personality(), 200);
        assertTrue(o.gratitude() > 0, "Ana viu o presente e ficou grata: " + o);
    }

    @Test
    void theftUnseenOnlyShowsInTheLedger() {
        WorldSim w = world(2);
        Settlement s = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Persona a = resident(w, s, "Ana", VILLAGER);
        w.stockIn(s, IRON, 10, StockReason.ADMIN, 0);
        DepotService d = depot(w);
        assertEquals(10, d.take(s, IRON, 10, 100));
        var out = d.settle(s, PLAYER, Map.of(IRON, -10), List.of(), true, s.center(), 100);
        assertFalse(out.seen());
        assertEquals(DepotService.Reaction.NONE, out.reaction());
        assertEquals(0, a.mind().opinionOf(Subject.player(PLAYER), a.personality(), 200).resentment(), 1e-6);
    }

    @Test
    void smallTheftSeenIsWarnedThenChasedAndReturningForgives() {
        WorldSim w = world(3);
        Settlement s = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Persona a = resident(w, s, "Ana", VILLAGER);
        w.stockIn(s, BREAD, 64, StockReason.ADMIN, 0);
        DepotService d = depot(w);
        d.take(s, BREAD, 3, 100);
        var first = d.settle(s, PLAYER, Map.of(BREAD, -3), List.of(a), true, s.center(), 100);
        assertEquals(DepotService.Reaction.WARN, first.reaction(), "roubo pequeno: só aviso");
        assertTrue(a.mind().opinionOf(Subject.player(PLAYER), a.personality(), 200).resentment() > 0);
        // Devolve tudo: o aviso acaba e não vira presente.
        d.put(s, BREAD, 3, 150);
        var back = d.settle(s, PLAYER, Map.of(BREAD, 3), List.of(a), true, s.center(), 150);
        assertEquals(DepotService.Reaction.FORGIVEN, back.reaction());
        assertEquals(0f, d.debt(PLAYER, s, 150));
        // Rouba de novo, avisado de novo; e outra vez: agora os guardas vão atrás.
        d.take(s, BREAD, 3, 200);
        assertEquals(DepotService.Reaction.WARN, d.settle(s, PLAYER, Map.of(BREAD, -3), List.of(a), true, s.center(), 200).reaction());
        d.take(s, BREAD, 1, 300);
        assertEquals(DepotService.Reaction.CHASE, d.settle(s, PLAYER, Map.of(BREAD, -1), List.of(a), true, s.center(), 300).reaction());
    }

    @Test
    void bigTheftSeenIsChasedAtOnce() {
        WorldSim w = world(4);
        Settlement s = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Persona a = resident(w, s, "Ana", VILLAGER);
        w.stockIn(s, IRON, 20, StockReason.ADMIN, 0);
        DepotService d = depot(w);
        d.take(s, IRON, 20, 100);
        assertEquals(DepotService.Reaction.CHASE, d.settle(s, PLAYER, Map.of(IRON, -20), List.of(a), true, s.center(), 100).reaction());
        assertTrue(d.debt(PLAYER, s, 100) >= DepotService.BIG_THEFT);
    }

    @Test
    void scarceItemsCostMore() {
        Prices p = new Prices(List.of(), ItemCatalog.of(Map.of(BREAD, 5)));
        assertTrue(p.price(BREAD, 0, 100) > p.price(BREAD, 100, 100));
        assertTrue(p.price(BREAD, 500, 0) >= p.base(BREAD) * Prices.CHEAPEST - 1e-6);
        assertTrue(p.price(BREAD, 0, 1000) <= p.base(BREAD) * Prices.DEAREST + 1e-6);
    }
}
