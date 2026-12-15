package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.economy.TradeDef;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Comerciante de fora: traz osso e corante para a tenda dos Goblins e leva sobras como pagamento. */
class TradeTest {
    static final Key BONE = Key.of("minecraft", "bone"), BROWN_DYE = Key.of("minecraft", "brown_dye"),
            LOG = Key.of("minecraft", "oak_log"), LEATHER = Key.of("minecraft", "leather");

    static final TradeDef GUILD = new TradeDef(Key.lwe("merchant_guild"), MERCHANT_GUILD,
            List.of(new TradeDef.Offer(BONE, 1f, 64), new TradeDef.Offer(BROWN_DYE, 2f, 32)),
            List.of(new TradeDef.Offer(LOG, 1f, 128), new TradeDef.Offer(LEATHER, 3f, 32)), 4, 1500);

    static BuildingPlan tent(Optional<SettlementTier> minTier) {
        return new BuildingPlan(new BuildingDef(Key.lwe("goblin_tent"), BuildingFunction.HOUSING, Key.lwe("goblin/goblin_tent"),
                List.of(GOBLIN), 0, List.of(), false, Optional.empty(), minTier),
                9, 8, 9, 100, Map.of(BONE, 10, BROWN_DYE, 6), Set.of(), 2, 0, Set.of());
    }

    static WorldSim world(int seed, BuildingPlan... plans) {
        WorldSim w = Fixtures.world(seed);
        w.setBlueprints(new dev.aetherfall.lwe.sim.build.Blueprints(List.of(plans), List.of()));
        w.setTradeDefinitions(List.of(GUILD));
        return w;
    }

    static Settlement goblins(WorldSim w, double x) {
        Settlement s = settlement(w, "Toca", MOSSFANG_CLAN, x, 0);
        for (int i = 0; i < 4; i++) resident(w, s, "g" + i, GOBLIN);
        s.setTier(SettlementTier.VILLAGE);
        w.stockIn(s, LOG, 100, StockReason.ADMIN, 0);
        return s;
    }

    static Settlement merchants(WorldSim w, double x) {
        Settlement m = settlement(w, "Mercado", MERCHANT_GUILD, x, 0);
        resident(w, m, "m0", VILLAGER);
        return m;
    }

    @Test
    void aTraderFromANearbyVillageBringsWhatTheTentNeedsAndTakesSurplus() {
        WorldSim w = world(1, tent(Optional.of(SettlementTier.VILLAGE)));
        Settlement s = goblins(w, 0);
        Settlement m = merchants(w, 600);
        var visit = w.traderVisit(s, 24000).orElseThrow(() -> new AssertionError("o comerciante não veio"));
        assertEquals(m.id(), visit.from());
        assertEquals(10, s.stockpile().count(BONE), "osso para a tenda");
        assertEquals(6, s.stockpile().count(BROWN_DYE), "corante para a tenda");
        // 10 ossos × 1 + 6 corantes × 2 = 22 pontos, pagos em troncos (a vila guarda 32 e tinha 100).
        assertEquals(78, s.stockpile().count(LOG), "pagou em troncos: " + visit.paid());
        assertEquals(22, m.stockpile().count(LOG), "os troncos foram para a vila do comerciante");
        assertTrue(s.ledger().toString().length() >= 0);
    }

    static final Key EMERALD = Key.of("minecraft", "emerald");

    @Test
    void theVillagePaysInEmeraldsFirstAndGoodsForTheRest() {
        WorldSim w = world(11, tent(Optional.of(SettlementTier.VILLAGE)));
        Settlement s = goblins(w, 0);
        w.stockIn(s, EMERALD, 5, StockReason.ADMIN, 0); // guarda 2, pode gastar 3 (36 pontos)
        Settlement m = merchants(w, 600);
        var visit = w.traderVisit(s, 24000).orElseThrow();
        // 22 pontos: 1 esmeralda (12) e 10 troncos.
        assertEquals(1, visit.paid().getOrDefault(EMERALD, 0), "pagou primeiro em esmeralda: " + visit.paid());
        assertEquals(4, s.stockpile().count(EMERALD));
        assertEquals(90, s.stockpile().count(LOG), "o resto em troncos: " + visit.paid());
        assertEquals(1, m.stockpile().count(EMERALD), "a esmeralda foi para a vila do comerciante");
    }

    @Test
    void theTraderBuysSurplusWithEmeraldsFromHisVillage() {
        WorldSim w = world(12, tent(Optional.of(SettlementTier.VILLAGE)));
        Settlement s = goblins(w, 0);
        Settlement m = merchants(w, 600);
        w.stockIn(m, EMERALD, 10, StockReason.ADMIN, 0);
        var visit = w.traderVisit(s, 24000).orElseThrow();
        // Pagou 22 troncos; sobram 46 vendáveis (100 − 32 guardados − 22): 3 esmeraldas por 36 troncos.
        assertEquals(3, s.stockpile().count(EMERALD), "vendeu sobras por esmeraldas: " + visit.bought());
        assertEquals(42, s.stockpile().count(LOG));
        assertEquals(7, m.stockpile().count(EMERALD));
        assertEquals(58, m.stockpile().count(LOG), "22 do pagamento + 36 comprados");
    }

    @Test
    void noTraderWithoutAMerchantVillageNearOrInPeace() {
        WorldSim w = world(2, tent(Optional.empty()));
        Settlement s = goblins(w, 0);
        merchants(w, 5000);
        assertTrue(w.traderVisit(s, 24000).isEmpty(), "vila do comerciante longe demais");
        Settlement near = merchants(w, 400);
        w.diplomacy().set(GOBLINOID, VILLAGER_LEAGUE, DiplomaticStatus.WAR, -80, 0);
        assertTrue(w.traderVisit(s, 24000).isEmpty(), "em guerra, o comerciante não vem");
        w.diplomacy().set(GOBLINOID, VILLAGER_LEAGUE, DiplomaticStatus.NEUTRAL, 0, 0);
        assertEquals(near.id(), w.traderVisit(s, 24000).orElseThrow().from());
    }

    @Test
    void aVillageThatCannotPayBuysOnlyWhatItCanAfford() {
        WorldSim w = world(3, tent(Optional.empty()));
        Settlement s = goblins(w, 0);
        w.stockOut(s, LOG, 100, StockReason.ADMIN, 0);
        w.stockIn(s, LOG, 40, StockReason.ADMIN, 0); // sobram 8 acima dos 32 guardados
        merchants(w, 300);
        var v = w.traderVisit(s, 24000).orElseThrow();
        int value = v.bought().getOrDefault(BONE, 0) + 2 * v.bought().getOrDefault(BROWN_DYE, 0);
        assertTrue(value <= 8, "comprou só o que pagava: " + v.bought());
        assertEquals(32, s.stockpile().count(LOG), "não vende o que guarda");
    }

    @Test
    void theTentWaitsForTheTierAndForTheMaterial() {
        WorldSim w = world(4, tent(Optional.of(SettlementTier.VILLAGE)));
        Settlement s = goblins(w, 0);
        s.setTier(SettlementTier.HAMLET);
        assertFalse(w.blueprints().canBuild(BuildingFunction.HOUSING, GOBLIN, s.tier()), "a tenda é de Vila");
        s.setTier(SettlementTier.VILLAGE);
        assertTrue(w.blueprints().canBuild(BuildingFunction.HOUSING, GOBLIN, s.tier()));
        for (int i = 4; i < 8; i++) resident(w, s, "g" + i, GOBLIN);
        assertTrue(w.planBuilding(s, 0, new java.util.SplittableRandom(1)).isEmpty(), "sem osso nem corante, não começa a tenda");
        merchants(w, 500);
        w.traderVisit(s, 24000).orElseThrow();
        assertTrue(w.planBuilding(s, 24000, new java.util.SplittableRandom(1)).isPresent(), "com o material comprado, planeja a tenda");
    }

    @Test
    void theLastVisitSurvivesSaveAndLoad() {
        WorldSim w = world(5, tent(Optional.empty()));
        Settlement s = goblins(w, 0);
        merchants(w, 300);
        var v = w.traderVisit(s, 24000).orElseThrow();
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        WorldSim w2 = new WorldSim(w.definitions(), dev.aetherfall.lwe.sim.world.SimConfig.DEFAULT, back, new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        var v2 = w2.lastTrade(w2.communities().settlement(s.id()).orElseThrow()).orElseThrow();
        assertEquals(v.bought(), v2.bought());
        assertEquals(v.tick(), v2.tick());
    }
}
