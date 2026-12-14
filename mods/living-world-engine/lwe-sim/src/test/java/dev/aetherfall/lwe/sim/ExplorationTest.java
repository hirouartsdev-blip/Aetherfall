package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.explore.ExplorationBook;
import dev.aetherfall.lwe.sim.explore.ExplorationService;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Expedições de exploração: saem, ficam fora, voltam com notícia e lembram o que acharam. */
class ExplorationTest {
    static final Key BREAD = Key.of("minecraft", "bread");

    static Settlement village(WorldSim w, String name, double x) {
        w.setCatalog(ItemCatalog.of(Map.of(BREAD, 5)));
        Settlement s = settlement(w, name, MERCHANT_GUILD, x, 0);
        for (int i = 0; i < 6; i++) resident(w, s, name + " " + i, VILLAGER);
        s.setTier(SettlementTier.HAMLET);
        w.stockIn(s, BREAD, 300, StockReason.ADMIN, 0);
        return s;
    }

    @Test
    void explorersLeaveAreAwayAndComeBackWithNews() {
        WorldSim w = world(31);
        Settlement s = village(w, "Vale", 0);
        UUID player = UUID.randomUUID();
        // A casa do jogador fica em todas as direções possíveis? Não: coloca bem no meio do caminho depois de ver o destino.
        ExplorationBook.Trip t = w.exploration().send(s, 100, new SplittableRandom(5)).orElseThrow();
        assertEquals(2, t.members().size());
        for (UUID m : t.members()) assertTrue(w.isAway(m), "explorador está fora");
        var mid = new dev.aetherfall.lwe.sim.space.Location(t.target().dimension(), (s.center().x() + t.target().x()) / 2,
                64, (s.center().z() + t.target().z()) / 2);
        w.exploration().setLandmarks(() -> List.of(new ExplorationService.Landmark("player_base", "a casa de Igor", mid,
                Optional.of(player))));
        assertTrue(w.exploration().consider(s, 200).isEmpty(), "uma expedição por vez");
        w.exploration().finish(t, t.back());
        for (UUID m : t.members()) assertFalse(w.isAway(m));
        var places = w.exploration().book().placesOf(s.id());
        assertTrue(places.stream().anyMatch(p -> p.owner().equals(Optional.of(player))), "lembra da casa do jogador: " + places);
        assertTrue(w.chronicle().book().entries().stream().anyMatch(e -> e.kind() == NewsKind.DISCOVERY
                && e.text().contains("casa de Igor")), "crônica");
    }

    @Test
    void explorersVisitingAnotherVillageBringItsNews() {
        WorldSim w = world(32);
        Settlement s = village(w, "Vale", 0);
        ExplorationBook.Trip t = w.exploration().send(s, 100, new SplittableRandom(9)).orElseThrow();
        Settlement other = settlement(w, "Longe", MERCHANT_GUILD, t.target().x(), t.target().z());
        var news = w.chronicle().record(NewsKind.ATTACKED, other.id(), "Longe foi atacada.", 1, 150);
        w.exploration().finish(t, t.back());
        assertTrue(w.chronicle().book().knows(s.id(), news.id()), "trouxeram a notícia de Longe");
    }

    @Test
    void tripsSurviveSave() {
        WorldSim w = world(33);
        Settlement s = village(w, "Vale", 0);
        ExplorationBook.Trip t = w.exploration().send(s, 100, new SplittableRandom(1)).orElseThrow();
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldSim w2 = new WorldSim(definitions(), w.config(), WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(),
                new BudgetScheduler());
        assertTrue(w2.isAway(t.members().get(0)));
        assertEquals("sul", ExplorationService.direction(at(0, 0), at(0, 100)));
        assertEquals("norte", ExplorationService.direction(at(0, 0), at(0, -100)));
    }
}
