package dev.aetherfall.lwe.sim;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.economy.Ledger;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.life.Inventory;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.LifeTest.BREAD;
import static dev.aetherfall.lwe.sim.LifeTest.FOOD;
import static dev.aetherfall.lwe.sim.LifeTest.LOG;
import static org.junit.jupiter.api.Assertions.*;

class LedgerTest {
    @Test
    void everyMovementIsBookedAndTheBooksBalance() {
        WorldSim w = world(21);
        w.setCatalog(FOOD);
        Settlement camp = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        for (int i = 0; i < 6; i++) resident(w, camp, "g" + i, GOBLIN);
        w.stockIn(camp, BREAD, 200, StockReason.ADMIN, 0);
        w.stockIn(camp, LOG, 40, StockReason.GATHERED, 10);
        w.stockOut(camp, LOG, 15, StockReason.WITHDRAWN, 20);
        LifeTest.run(w, 0, 10 * SimTime.TICKS_PER_DAY);   // dez dias comendo do estoque

        Ledger l = camp.ledger();
        assertTrue(l.reconcile(camp.stockpile()).isEmpty(), "livro fora de conciliação: " + l.reconcile(camp.stockpile()));
        long eaten = -l.flow(BREAD, StockReason.CONSUMED);
        assertTrue(eaten > 0, "comeram do estoque");
        assertEquals(200 - eaten, camp.stockpile().count(BREAD));
        assertEquals(25, camp.stockpile().count(LOG));
        assertEquals(-15, l.flow(LOG, StockReason.WITHDRAWN));
        assertFalse(l.recent().isEmpty());
    }

    @Test
    void onlyWhatFitsIsBooked() {
        WorldSim w = world(22);
        Settlement camp = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        camp.stockpile().setSlots(1);
        assertEquals(64, w.stockIn(camp, LOG, 100, StockReason.GATHERED, 0), "só cabe uma pilha");
        assertEquals(0, w.stockOut(camp, BREAD, 5, StockReason.CONSUMED, 0), "não sai o que não existe");
        assertEquals(64, camp.ledger().flow(LOG, StockReason.GATHERED));
        assertEquals(0, camp.ledger().flow(BREAD, StockReason.CONSUMED));
        assertTrue(camp.ledger().reconcile(camp.stockpile()).isEmpty());
    }

    @Test
    void booksSurviveSaveAndOldStockBecomesOpeningBalance() {
        WorldSim w = world(23);
        Settlement camp = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        w.stockIn(camp, LOG, 30, StockReason.GATHERED, 0);
        w.stockOut(camp, LOG, 4, StockReason.STOLEN, 5);
        JsonElement saved = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        Settlement back = LifeTest.wrap(WorldData.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow())
                .communities().settlement(camp.id()).orElseThrow();
        assertEquals(-4, back.ledger().flow(LOG, StockReason.STOLEN));
        assertTrue(back.ledger().reconcile(back.stockpile()).isEmpty());

        // Estoque de um save sem livro (Fase 3 inicial): vira saldo de abertura e o livro já nasce conciliado.
        Inventory old = new Inventory(27);
        old.add(BREAD, 12);
        Ledger opened = Ledger.openingFrom(old);
        assertEquals(12, opened.opening(BREAD));
        assertTrue(opened.reconcile(old).isEmpty());
    }

    @Test
    void tamperingIsDetected() {
        WorldSim w = world(24);
        Settlement camp = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        w.stockIn(camp, LOG, 10, StockReason.GATHERED, 0);
        camp.stockpile().add(LOG, 3);   // mudança por fora do livro
        assertEquals(1, camp.ledger().reconcile(camp.stockpile()).size());
    }
}
