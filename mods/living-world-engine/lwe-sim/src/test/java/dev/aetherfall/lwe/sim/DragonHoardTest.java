package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.threat.BeastKind;
import dev.aetherfall.lwe.sim.threat.ThreatBook;
import dev.aetherfall.lwe.sim.threat.ThreatService;
import dev.aetherfall.lwe.sim.time.SimTime;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Expedição ao tesouro do ninho de dragão e o dragão da facção (muito raro). */
class DragonHoardTest {
    static final Key GOLD = Key.of("minecraft", "gold_ingot");
    static final Key CAVE = Key.of("iceandfire", "fire_dragon_cave");

    static List<Persona> fighters(BeastTest.Fix f) {
        List<Persona> out = new ArrayList<>();
        for (Persona p : f.w().war().defenders(f.s())) if (f.w().war().isFighter(p)) out.add(p);
        return out;
    }

    @Test
    void emptyCaveGivesGoldWithLittleRisk() {
        BeastTest.Fix f = BeastTest.village(11, 8, 4);
        var cave = f.t().structureFound("dragon", CAVE, at(300, 0), 0).orElseThrow();
        cave.cleared = true;
        var e = f.t().expedition(f.s(), cave, fighters(f), 1000, new SplittableRandom(3));
        assertTrue(e.won() && !e.fought());
        assertTrue(e.gold() >= 16 && f.s().stockpile().count(GOLD) == e.gold(), "ouro no estoque: " + e.gold());
        assertTrue(e.dead() <= 1);
        assertTrue(cave.looted == 1000, "o tesouro foi levado");
    }

    @Test
    void liveDragonIsAFightAndWeakPartiesDie() {
        BeastTest.Fix weak = BeastTest.village(12, 6, 2);
        var nest = weak.t().structureFound("dragon", CAVE, at(300, 0), 0).orElseThrow();
        nest.power = 1.6f;
        var e = weak.t().expedition(weak.s(), nest, fighters(weak), 1000, new SplittableRandom(4));
        assertTrue(e.fought() && !e.won(), "3 guardas contra um dragão grande perdem");
        assertTrue(e.dead() >= e.party() / 2, "perdas pesadas: " + e.dead() + "/" + e.party());
        assertEquals(0, weak.s().stockpile().count(GOLD));
        assertFalse(nest.cleared);
    }

    @Test
    void aStrongTownSometimesBringsAnEggThatHatchesAndGrows() {
        int eggs = 0, wins = 0;
        for (int seed = 0; seed < 60; seed++) {
            BeastTest.Fix f = BeastTest.village(100 + seed, 24, 2);
            var nest = f.t().structureFound("dragon", CAVE, at(300, 0), 0).orElseThrow();
            nest.power = 0.5f; // dragão jovem
            var e = f.t().expedition(f.s(), nest, fighters(f), 0, new SplittableRandom(seed));
            if (e.won()) wins++;
            if (!e.egg()) continue;
            eggs++;
            var d = f.t().book().dragonOf(f.s().id()).orElseThrow();
            assertEquals("fire", d.variant);
            assertEquals(0, d.stage(SimTime.daysToTicks(1)), "ainda é ovo");
            assertEquals(1, d.stage(SimTime.daysToTicks(ThreatService.HATCH_DAYS)), "chocou");
            assertEquals(4, d.stage(SimTime.daysToTicks(ThreatService.HATCH_DAYS + 60)), "cresce até o estágio 4");
            float before = f.t().defense(f.s(), BeastKind.TROLL);
            assertTrue(before > 0);
        }
        assertTrue(wins >= 10 && wins <= 50, "12 guardas contra um dragão jovem: luta perigosa, nem sempre vencem: " + wins);
        assertTrue(eggs >= 1 && eggs <= 20, "ovo é raro: " + eggs + " em " + wins + " vitórias");
    }

    @Test
    void expeditionsAreRareAndNeedAStrongVillage() {
        BeastTest.Fix small = BeastTest.village(13, 2, 6);
        small.s().setTier(SettlementTier.VILLAGE);
        small.t().structureFound("dragon", CAVE, at(200, 0), 0);
        for (int d = 0; d < 50; d++)
            assertTrue(small.t().expeditionDay(small.s(), SimTime.daysToTicks(d), new SplittableRandom(d)).isEmpty(), "2 guardas não vão");
        BeastTest.Fix big = BeastTest.village(14, 10, 4);
        big.s().setTier(SettlementTier.VILLAGE);
        big.t().structureFound("dragon", CAVE, at(200, 0), 0);
        int n = 0;
        long last = -1;
        for (int d = 0; d < 120; d++) {
            long now = SimTime.daysToTicks(d);
            if (big.t().expeditionDay(big.s(), now, new SplittableRandom(d * 7L)).isPresent()) {
                if (last >= 0) assertTrue(now - last >= SimTime.daysToTicks(ThreatService.EXPEDITION_REST_DAYS));
                last = now;
                n++;
            }
        }
        assertTrue(n >= 1 && n <= 8, "expedições em 120 dias: " + n);
    }

    @Test
    void dragonAndExpeditionsSurviveSave() {
        BeastTest.Fix f = BeastTest.village(15, 0, 4);
        var cave = f.t().structureFound("dragon", Key.of("iceandfire", "ice_dragon_roost"), at(100, 0), 0).orElseThrow();
        cave.looted = 77;
        var json = ThreatBook.CODEC.encodeStart(JsonOps.INSTANCE, f.t().book()).getOrThrow();
        var back = ThreatBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(77, back.lairs().iterator().next().looted);
    }
}
