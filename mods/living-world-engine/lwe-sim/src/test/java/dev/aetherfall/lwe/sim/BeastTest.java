package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.threat.BeastEvents;
import dev.aetherfall.lwe.sim.threat.BeastKind;
import dev.aetherfall.lwe.sim.threat.ThreatBook;
import dev.aetherfall.lwe.sim.threat.ThreatConfig;
import dev.aetherfall.lwe.sim.threat.ThreatService;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Feras grandes (Ice and Fire) longe dos jogadores: covis, ataques raros em números, troféus e conserto. */
class BeastTest {
    static final Key PLANKS = Key.of("minecraft", "oak_planks");
    static final Key FIRE_DRAGON = Key.of("iceandfire", "fire_dragon");

    public record Fix(WorldSim w, Settlement s, ThreatService t, Building house) {}

    public static Fix village(long seed, int guards, int farmers) {
        WorldSim w = WarTest.world(seed);
        Settlement s = settlement(w, "Vila do Vale", MERCHANT_GUILD, 0, 0);
        WarTest.people(w, s, VILLAGER, WarTest.GUARD, guards);
        WarTest.people(w, s, VILLAGER, WarTest.FARMER, farmers);
        w.stockIn(s, WarTest.BREAD, 60, StockReason.ADMIN, 0);
        w.stockIn(s, PLANKS, 200, StockReason.ADMIN, 0);
        Building house = new Building(UUID.randomUUID(), Key.lwe("house"), 10, 64, 10, 0, 7, 7, 100, 100,
                Map.of(PLANKS, 80), Map.of(PLANKS, 80), Building.Stage.DONE, 0);
        s.buildings().add(house);
        return new Fix(w, s, new ThreatService(w, new ThreatBook()), house);
    }

    @Test
    void sightingsJoinTheSameLairAndDeathClearsIt() {
        Fix f = village(1, 2, 4);
        var a = f.t().sighted("dragon", FIRE_DRAGON, at(150, 0), 1f, 0);
        var b = f.t().sighted("dragon", FIRE_DRAGON, at(180, 20), 1.3f, 10);
        assertSame(a, b, "fera vista perto do covil conhecido é a mesma");
        assertEquals(1.3f, b.power, 1e-6);
        assertEquals(List.of(a), f.t().threatsTo(f.s()));
        var far = f.t().sighted("troll", Key.of("iceandfire", "troll"), at(2000, 0), 1f, 20);
        assertFalse(f.t().threatsTo(f.s()).contains(far), "troll longe não ameaça a vila");
        f.t().slain("dragon", at(170, 10), Optional.empty(), 30);
        assertTrue(a.cleared);
        assertTrue(f.t().threatsTo(f.s()).isEmpty(), "covil vazio não ataca");
    }

    @Test
    void dragonVictoryKillsBurnsAndCostsFood() {
        Fix f = village(2, 0, 9);  // sem guardas: o dragão vence
        var lair = f.t().sighted("dragon", FIRE_DRAGON, at(60, 0), 1.5f, 0);
        List<Object> events = new ArrayList<>();
        f.w().bus().subscribe(BeastEvents.Raided.class, events::add);
        int before = f.s().residents().size();
        ThreatBook.Raid r = f.t().raid(f.s(), lair, 1000, new SplittableRandom(5));
        assertFalse(r.repelled());
        assertTrue(r.dead() >= 1 && r.dead() <= Math.floor(before * ThreatConfig.DEFAULT.maxDeadShare()), "mortos: " + r.dead());
        assertEquals(before - r.dead(), f.s().residents().size());
        assertEquals(1, r.burned(), "a única casa pronta queimou");
        assertTrue(r.foodLost() > 0 && f.s().stockpile().count(WarTest.BREAD) < 60);
        assertEquals(1, f.t().repairsOf(f.s()).size());
        assertEquals(1, events.size(), "evento para a crônica e os boatos");
    }

    @Test
    void strongGarrisonRepelsAndEventuallyKillsTheBeast() {
        Fix f = village(3, 14, 4);
        var lair = f.t().sighted("troll", Key.of("iceandfire", "troll"), at(40, 0), 1f, 0);
        boolean slain = false;
        for (int i = 0; i < 10 && !slain; i++) {
            ThreatBook.Raid r = f.t().raid(f.s(), lair, 1000L * i, new SplittableRandom(i));
            assertTrue(r.repelled(), "14 guardas rechaçam um troll");
            slain = r.slain();
        }
        assertTrue(slain, "ferido muitas vezes, o troll morre");
        assertTrue(lair.cleared);
        assertTrue(f.s().stockpile().count(Key.of("iceandfire", "troll_tusk")) >= 1, "troféu no estoque");
    }

    @Test
    void repairsPayMaterialOverDays() {
        Fix f = village(4, 0, 9);
        var lair = f.t().sighted("dragon", FIRE_DRAGON, at(60, 0), 1.5f, 0);
        f.t().raid(f.s(), lair, 0, new SplittableRandom(5));
        int need = f.t().repairsOf(f.s()).get(0).itemsLeft();
        assertTrue(need > 0);
        int planks = f.s().stockpile().count(PLANKS);
        f.t().repairDay(f.s(), SimTime.TICKS_PER_DAY);
        assertTrue(f.s().stockpile().count(PLANKS) < planks, "o conserto gasta tábua");
        for (int d = 2; d < 6; d++) f.t().repairDay(f.s(), d * SimTime.TICKS_PER_DAY);
        assertTrue(f.t().repairsOf(f.s()).isEmpty(), "reconstruída em poucos dias com material");
        assertEquals(planks - need, f.s().stockpile().count(PLANKS));
    }

    @Test
    void raidsAreRareAndRest() {
        // 60 dias, uma vila colada num ninho de dragão: alguns ataques, nunca dois dentro do descanso.
        Fix f = village(6, 3, 8);
        f.t().sighted("dragon", FIRE_DRAGON, at(30, 0), 1f, 0);
        int raids = 0;
        long lastTick = -1;
        for (int d = 0; d < 60; d++) {
            long now = d * SimTime.TICKS_PER_DAY;
            var r = f.t().roll(f.s(), now, new SplittableRandom(d * 77L));
            if (r.isPresent()) {
                raids++;
                if (lastTick >= 0) assertTrue(now - lastTick >= SimTime.daysToTicks(ThreatConfig.DEFAULT.villageRestDays()));
                lastTick = now;
            }
            f.w().stockIn(f.s(), WarTest.BREAD, 5, StockReason.ADMIN, now);
        }
        assertTrue(raids >= 1 && raids <= 6, "ataques em 60 dias: " + raids);
        f.t().setConfig(new ThreatConfig(0, 6, 4, 0.34));
        for (int d = 60; d < 200; d++)
            assertTrue(f.t().roll(f.s(), d * SimTime.TICKS_PER_DAY, new SplittableRandom(d)).isEmpty(), "frequência 0 = nunca");
    }

    @Test
    void sliceSkipsVillagesWithBodies() {
        Fix f = village(7, 0, 6);
        f.t().setConfig(new ThreatConfig(1000, 0, 0, 0.34)); // sempre ataca
        f.t().sighted("dragon", FIRE_DRAGON, at(10, 0), 1f, 0);
        f.w().setEmbodied(id -> true);
        f.t().slice(0, Budget.unlimited());
        assertTrue(f.t().book().raids().isEmpty(), "com jogador perto, o ataque é de verdade, não em números");
        f.w().setEmbodied(id -> false);
        f.t().slice(SimTime.TICKS_PER_DAY, Budget.unlimited());
        assertEquals(1, f.t().book().raids().size());
    }

    @Test
    void bookSurvivesSaveAndLoad() {
        Fix f = village(8, 0, 9);
        var lair = f.t().structureFound("dragon", Key.of("iceandfire", "ice_dragon_cave"), at(80, 0), 5).orElseThrow();
        f.t().raid(f.s(), lair, 100, new SplittableRandom(1));
        f.t().book().addScar(new ThreatBook.Scar(f.s().id(), f.house().id(), 12345L, 100));
        var json = ThreatBook.CODEC.encodeStart(JsonOps.INSTANCE, f.t().book()).getOrThrow();
        ThreatBook back = ThreatBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(1, back.lairs().size());
        assertEquals(Optional.of("ice"), back.lairs().iterator().next().variant());
        assertEquals(1, back.raids().size());
        assertEquals(f.t().book().repairs().size(), back.repairs().size());
        assertEquals(1, back.scars().size());
        // Save sem nada (versão antiga do mod) também lê.
        assertTrue(ThreatBook.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).result().isPresent());
        assertEquals(Optional.of("fire"), new ThreatBook.Lair(UUID.randomUUID(), "dragon", Optional.of(FIRE_DRAGON), Optional.empty(),
                new Location(Location.OVERWORLD, 0, 0, 0), 1, 0, 0, -1, 0, false).variant());
        assertTrue(BeastKind.of("hydra").isPresent());
    }
}
