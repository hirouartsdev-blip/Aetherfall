package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.build.WallOutline;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.settlement.WallWork;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.ConstructionTest.*;
import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Muralha nos números: quando começa, quanto anda, quando cresce e o que vai no save. */
class WallServiceTest {
    static Building house(Settlement s, BuildingPlan p, int x, int z) {
        Building b = new Building(UUID.randomUUID(), p.def().id(), x, 64, z, 0, 7, 7, 10, 0, Map.of(), Map.of(), Building.Stage.PLANNED, 0);
        b.adminComplete();
        s.buildings().add(b);
        return b;
    }

    static void days(WorldSim w, Settlement s, int from, int n) {
        SplittableRandom r = new SplittableRandom(7);
        for (int d = from; d < from + n; d++) w.walls().day(s, (long) d * SimTime.TICKS_PER_DAY, r);
    }

    static BuildingPlan of(String id, dev.aetherfall.lwe.sim.build.BuildingFunction f) {
        return HamletGrowthTest.plan(id, f, 0, 0, 40, 40);
    }

    @Test
    void theWallWaitsForFiveHousesFifteenResidentsAFarmAndAPen() {
        BuildingPlan hut = hut(2), field = of("field", dev.aetherfall.lwe.sim.build.BuildingFunction.FARM),
                pen = of("pen", dev.aetherfall.lwe.sim.build.BuildingFunction.PEN);
        WorldSim w = world(81, hut, field, pen);
        Settlement s = village(w, FOREST_BEACH); // 10 moradores
        for (int i = 0; i < 5; i++) house(s, hut, 12 * (i % 3) - 12, 12 * (i / 3) - 6);
        days(w, s, 0, 60);
        assertTrue(w.walls().of(s).isEmpty(), "5 casas e 10 moradores: ainda não");
        for (int i = 0; i < 5; i++) resident(w, s, "m" + i, GOBLIN);
        days(w, s, 60, 60);
        assertTrue(w.walls().of(s).isEmpty(), "15 moradores sem plantação nem criadouro: ainda não");
        house(s, field, 24, 6);
        days(w, s, 120, 60);
        assertTrue(w.walls().of(s).isEmpty(), "sem criadouro: ainda não");
        house(s, pen, 24, -10);
        assertTrue(w.walls().ready(s), w.walls().missing(s));
        days(w, s, 180, 120);
        WallWork first = w.walls().of(s).orElseThrow();
        assertEquals(WallWork.Stage.FENCE, first.stage(), "começa pequeno");
        int wide = w.walls().trace(s, GOBLIN, WallWork.Stage.PALISADE).size();
        assertTrue(first.loop().size() < wide, "o primeiro é colado nas casas, menor que a paliçada: " + first.loop().size() + " contra " + wide);
        first.advance(first.total(), 400 * SimTime.TICKS_PER_DAY);
        days(w, s, 400, 3);
        assertEquals(WallWork.Stage.FENCE, w.walls().of(s).orElseThrow().stage(), "com 15 moradores continua o pequeno");
        for (int i = 0; i < 10; i++) resident(w, s, "n" + i, GOBLIN);
        days(w, s, 410, 1);
        WallWork pal = w.walls().of(s).orElseThrow();
        assertEquals(WallWork.Stage.PALISADE, pal.stage(), "25 moradores: paliçada com corredor, maior");
        assertEquals(2, pal.generation());
        assertEquals(first.loop(), pal.oldLoop(), "o muro pequeno é desmanchado depois");
    }

    @Test
    void theWallTakesLogsAndCloses() {
        BuildingPlan hut = hut(2);
        WorldSim w = world(82, hut);
        Settlement s = village(w, FOREST_BEACH);
        for (int i = 0; i < 5; i++) house(s, hut, 12 * (i % 3) - 12, 12 * (i / 3) - 6);
        WallWork wall = w.walls().start(s, GOBLIN, 1, WallWork.Stage.PALISADE, java.util.List.of(), 0);
        // Toda casa dentro do anel.
        var in = WallOutline.insideOf(wall.loop());
        for (Building b : s.buildings()) assertTrue(in.contains(WallOutline.key(b.x(), b.z())), "casa dentro: " + b.x() + "," + b.z());
        assertFalse(w.walls().outgrown(s, wall));
        // Sem tronco, não anda; com tronco, anda e gasta.
        s.stockpile().remove(LOG, s.stockpile().count(LOG));
        w.walls().work(s, wall, 10);
        assertEquals(0, wall.built(), "sem tronco nenhum bloco");
        w.stockIn(s, LOG, 2000, StockReason.ADMIN, 0);
        int before = s.stockpile().count(LOG);
        int day = 1;
        for (; day < 200 && !wall.done(); day++) w.walls().work(s, wall, (long) day * SimTime.TICKS_PER_DAY);
        System.out.println("muro de " + wall.loop().size() + " colunas, " + wall.total() + " blocos, pronto no dia " + day
                + ", troncos gastos " + (before - s.stockpile().count(LOG)));
        assertTrue(wall.done(), "o muro fica pronto");
        assertTrue(before - s.stockpile().count(LOG) >= wall.total() / 3 - 3, "gastou um tronco a cada 3 blocos");
        // Uma casa nova lá fora: anel novo, maior, que leva o velho.
        house(s, hut, 70, 0);
        assertTrue(w.walls().outgrown(s, wall));
        days(w, s, day, 1);
        WallWork next = w.walls().of(s).orElseThrow();
        assertEquals(2, next.generation());
        assertEquals(wall.loop(), next.oldLoop(), "o anel velho fica para ser desmanchado");
        assertTrue(next.loop().size() > wall.loop().size(), "o anel novo é maior");
        // Goblins, mesmo na Cidade, nunca fazem pedra.
        s.setTier(SettlementTier.TOWN);
        for (int d = 0; d < 400 && !next.done(); d++) w.walls().work(s, next, (long) (day + d) * SimTime.TICKS_PER_DAY);
        days(w, s, day + 500, 3);
        assertEquals(WallWork.Stage.PALISADE, w.walls().of(s).orElseThrow().stage(), "Goblin não faz muralha de pedra");
    }

    @Test
    void theWallSurvivesSaveAndLoad() {
        BuildingPlan hut = hut(2);
        WorldSim w = world(83, hut);
        Settlement s = village(w, FOREST_BEACH);
        for (int i = 0; i < 5; i++) house(s, hut, 12 * (i % 3) - 12, 12 * (i / 3) - 6);
        WallWork wall = w.walls().start(s, GOBLIN, 1, WallWork.Stage.PALISADE, java.util.List.of(), 0);
        wall.advance(100, 5);
        var enc = WorldData.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, enc).getOrThrow();
        WorldSim w2 = new WorldSim(w.definitions(), w.config(), back, new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        WallWork loaded = w2.communities().wall(s.id()).orElseThrow();
        assertEquals(wall.loop(), loaded.loop());
        assertEquals(100, loaded.built());
        assertEquals(wall.total(), loaded.total());
    }
}
