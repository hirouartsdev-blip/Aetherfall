package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.chronicle.ChronicleEntry;
import dev.aetherfall.lwe.sim.chronicle.ChronicleService;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * O critério do item 2.1: depois de 5 dias de jogo rodando o relógio normal da simulação, conversar com
 * um NPC dá notícias reais de outras vilas (e as vilas têm líder).
 */
class FiveDaysTest {
    static final Key BREAD = Key.of("minecraft", "bread");

    @Test
    void afterFiveDaysNpcsTellRealNewsFromOtherVillages() {
        WorldSim w = world(77);
        w.setCatalog(ItemCatalog.of(Map.of(BREAD, 5)));
        Settlement vale = village(w, "Vale", 0), ponte = village(w, "Ponte", 900), longe = village(w, "Longe", 2500);
        long day = SimTime.TICKS_PER_DAY;
        for (long t = 0; t <= 5 * day; t += 20) {
            if (t == day) w.chronicle().record(dev.aetherfall.lwe.sim.chronicle.NewsKind.ATTACKED, longe.id(), "Longe resistiu a um ataque de bandidos.", 3, t);
            w.scheduler().tick(t, 1_000_000_000L);
        }
        for (Settlement s : List.of(vale, ponte, longe)) assertTrue(w.leaders().leaderOf(s).isPresent(), s.name() + " tem líder");
        List<ChronicleService.Telling> told = w.chronicle().tell(vale.id(), UUID.randomUUID(), 5 * day, 10);
        List<String> texts = told.stream().map(t -> t.entry().text()).toList();
        System.out.println("Crônica depois de 5 dias (" + w.chronicle().book().size() + " acontecimentos):");
        for (ChronicleEntry e : w.chronicle().book().entries()) System.out.println("  dia " + (SimTime.day(e.tick()) + 1) + ": " + e.text());
        System.out.println("Um NPC de Vale contaria: " + texts);
        assertTrue(told.stream().anyMatch(t -> !t.local()), "Vale sabe de outras vilas: " + texts);
        assertTrue(texts.stream().anyMatch(t -> t.contains("Longe resistiu")),
                "a notícia de Longe atravessou a região (via Ponte): " + texts);
    }

    static Settlement village(WorldSim w, String name, double x) {
        Settlement s = settlement(w, name, MERCHANT_GUILD, x, 0);
        for (int i = 0; i < 6; i++) resident(w, s, name + " " + i, VILLAGER);
        s.setTier(SettlementTier.HAMLET);
        w.stockIn(s, BREAD, 400, StockReason.ADMIN, 0);
        return s;
    }
}
