package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.caravan.Caravan;
import dev.aetherfall.lwe.sim.caravan.CaravanConfig;
import dev.aetherfall.lwe.sim.caravan.CaravanEvents;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.diplomacy.Motive;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.WarTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Caravanas: nascem da falta e da sobra, viajam, entregam, são emboscadas e a vila responde. */
class CaravanTest {
    static final Key COBBLE = new Key("minecraft", "cobblestone"), LOG = new Key("minecraft", "oak_log");

    /** Sem emboscada (para os testes de viagem serem certos). */
    static final CaravanConfig SAFE = new CaravanConfig(true, 900, 2, 6f, 256, 90, 2, 0f, 1f, 0f, 320, 8, 500);

    record Pair(WorldSim w, Settlement quarry, Settlement town) {}

    /** Uma pedreira com pedra sobrando e uma vila irmã, da mesma facção, sem pedra para a reserva. */
    static Pair pair(long seed) {
        WorldSim w = WarTest.world(seed);
        w.caravans().setConfig(SAFE);
        Settlement quarry = settlement(w, "Pedreira", MERCHANT_GUILD, 0, 0);
        Settlement town = settlement(w, "Vila Alta", MERCHANT_GUILD, 450, 0);
        quarry.setTier(SettlementTier.HAMLET);
        town.setTier(SettlementTier.VILLAGE);
        people(w, quarry, VILLAGER, FARMER, 3);
        people(w, quarry, VILLAGER, GUARD, 4);
        people(w, town, VILLAGER, FARMER, 4);
        w.stockIn(quarry, COBBLE, 300, StockReason.ADMIN, 0);
        w.stockIn(quarry, BREAD, 200, StockReason.ADMIN, 0);
        w.stockIn(town, BREAD, 200, StockReason.ADMIN, 0);
        w.stockIn(town, LOG, 200, StockReason.ADMIN, 0);
        return new Pair(w, quarry, town);
    }

    static void travel(WorldSim w, long from, long until) {
        for (long t = from; t <= until; t += 200) w.caravans().advance(t);
    }

    @Test
    void surplusStoneGoesToTheSisterVillageThatLacksIt() {
        Pair p = pair(1);
        List<Object> events = new ArrayList<>();
        p.w().bus().subscribe(CaravanEvents.Arrived.class, events::add);
        p.w().bus().subscribe(CaravanEvents.Ended.class, events::add);
        Caravan c = p.w().caravans().council(p.quarry(), 0).orElseThrow(() -> new AssertionError("nenhuma caravana saiu"));
        assertEquals(p.town().id(), c.dest().orElseThrow());
        assertTrue(c.cargo().getOrDefault(COBBLE, 0) >= 64, "levou pedra para a reserva da vila: " + c.cargo());
        assertTrue(p.quarry().stockpile().count(COBBLE) >= 32, "a pedreira guarda o mínimo dela");
        assertEquals(3, c.members().size(), "carroceiro e 2 guardas de escolta");
        Persona driver = p.w().personas().get(c.driver().orElseThrow()).orElseThrow();
        assertFalse(p.w().war().isFighter(driver), "quem leva a carroça não é guarda");
        assertTrue(p.w().isAway(driver.id()), "o carroceiro está fora de casa");
        // 450 blocos a 90 por hora: umas 5 horas para ir e 5 para voltar.
        travel(p.w(), 200, 12_000);
        assertTrue(p.town().stockpile().count(COBBLE) >= 64, "a pedra chegou");
        assertTrue(p.w().chronicle().book().entries().stream().anyMatch(x -> x.kind() == dev.aetherfall.lwe.sim.chronicle.NewsKind.TRADE_ROUTE),
                "a rota nova entrou na crônica");
        assertTrue(events.stream().anyMatch(e -> e instanceof CaravanEvents.Arrived), "chegou");
        assertTrue(events.stream().anyMatch(e -> e instanceof CaravanEvents.Ended), "voltou para casa");
        assertTrue(p.w().caravans().book().all().isEmpty());
        assertFalse(p.w().isAway(driver.id()));
        assertTrue(driver.location().horizontalDistance(p.quarry().center()) < 20, "o carroceiro está em casa");
    }

    @Test
    void hungryVillageReceivesFood() {
        Pair p = pair(2);
        p.w().stockOut(p.town(), BREAD, 200, StockReason.ADMIN, 0);
        p.w().stockIn(p.town(), COBBLE, 64, StockReason.ADMIN, 0);
        Caravan c = p.w().caravans().council(p.quarry(), 0).orElseThrow();
        assertTrue(c.cargo().getOrDefault(BREAD, 0) > 0, "levou pão para quem está com fome: " + c.cargo());
        assertTrue(p.w().reserveDays(p.quarry()) >= 5, "e não deixou a casa passar fome");
    }

    @Test
    void oneCaravanAtATimeAndARestBetweenTrips() {
        Pair p = pair(3);
        assertTrue(p.w().caravans().council(p.quarry(), 0).isPresent());
        assertTrue(p.w().caravans().council(p.quarry(), 24_000).isEmpty(), "ainda está na estrada");
        travel(p.w(), 200, 12_000);
        p.w().stockIn(p.quarry(), COBBLE, 300, StockReason.ADMIN, 0);
        p.w().stockOut(p.town(), COBBLE, 1000, StockReason.ADMIN, 0);
        assertTrue(p.w().caravans().council(p.quarry(), 30_000).isEmpty(), "descansa 2 dias entre viagens");
        assertTrue(p.w().caravans().council(p.quarry(), 50_000).isPresent());
    }

    @Test
    void noCaravanToAHostilePeople() {
        WorldSim w = WarTest.world(4);
        w.caravans().setConfig(SAFE);
        Settlement quarry = settlement(w, "Pedreira", MERCHANT_GUILD, 0, 0);
        Settlement camp = settlement(w, "Acampamento", PILLAGER_LEGION, 400, 0);
        quarry.setTier(SettlementTier.HAMLET);
        camp.setTier(SettlementTier.VILLAGE);
        people(w, quarry, VILLAGER, FARMER, 3);
        people(w, camp, ILLAGER, FARMER, 3);
        w.stockIn(quarry, COBBLE, 300, StockReason.ADMIN, 0);
        w.stockIn(quarry, BREAD, 200, StockReason.ADMIN, 0);
        assertTrue(w.caravans().council(quarry, 0).isEmpty());
    }

    @Test
    void monstersBeatAWeakCaravanAndThePatrolRecoversTheCargo() {
        Pair p = pair(5);
        List<Object> events = new ArrayList<>();
        p.w().bus().subscribe(CaravanEvents.PatrolSent.class, events::add);
        p.w().bus().subscribe(CaravanEvents.PatrolDone.class, events::add);
        Caravan c = p.w().caravans().council(p.quarry(), 0).orElseThrow();
        travel(p.w(), 200, 1000); // um pouco de estrada
        // Sem escolta: os guardas morrem antes (só sobra o carroceiro) e os monstros vencem.
        List<Persona> alive = new ArrayList<>();
        for (var id : c.members()) p.w().personas().get(id).ifPresent(alive::add);
        for (Persona g : alive) if (p.w().war().isFighter(g)) p.w().killPersona(g, 1000);
        alive.removeIf(x -> !x.alive());
        var a = p.w().caravans().ambush(c, alive, null, "monstros", new Random(9), 1000);
        assertFalse(a.held(), "um carroceiro sozinho não aguenta 2 a 5 monstros");
        assertFalse(p.w().caravans().book().spills().isEmpty(), "a carga ficou espalhada na estrada");
        travel(p.w(), 1000, 29_000); // quem sobrou volta para casa e conta
        // Contrata mais guardas para ter quem mandar (a pedreira tinha 4; 2 morreram).
        people(p.w(), p.quarry(), VILLAGER, GUARD, 4);
        long t = 30_000; // um dia depois a vila sabe
        Optional<Caravan> patrol = p.w().caravans().council(p.quarry(), t);
        assertTrue(patrol.isPresent(), "a vila mandou uma patrulha");
        assertEquals(Caravan.Kind.PATROL, patrol.get().kind());
        assertTrue(patrol.get().members().size() >= 2);
        travel(p.w(), t, t + 12_000);
        assertTrue(events.stream().anyMatch(e -> e instanceof CaravanEvents.PatrolDone), "a patrulha chegou ao lugar");
        assertTrue(p.w().caravans().book().spills().isEmpty(), "o lugar foi limpo");
    }

    @Test
    void raidersFromAHostileVillageLeaveAGrievance() {
        Pair p = pair(6);
        Settlement camp = settlement(p.w(), "Acampamento", PILLAGER_LEGION, 225, 200);
        people(p.w(), camp, ILLAGER, SOLDIER, 6);
        Caravan c = p.w().caravans().council(p.quarry(), 0).orElseThrow();
        travel(p.w(), 200, 2000);
        List<Persona> alive = new ArrayList<>();
        for (var id : c.members()) p.w().personas().get(id).ifPresent(alive::add);
        var a = p.w().caravans().ambush(c, alive, camp, "bandidos", new Random(3), 2000);
        assertTrue(a.foe().startsWith("faction:"));
        var bond = p.w().diplomacyService().book().find(VILLAGER_LEAGUE, ILLAGER_EMPIRE).orElseThrow();
        assertTrue(bond.grievances().stream().anyMatch(g -> g.motive() == Motive.CARAVAN_ATTACKED && g.by().equals(VILLAGER_LEAGUE)),
                "a Liga guardou a queixa: " + bond.grievances());
        assertTrue(bond.tension() > 0);
        if (!a.held()) assertFalse(camp.stockpile().isEmpty(), "o saque foi para o acampamento");
        assertNotEquals(DiplomaticStatus.WAR, p.w().diplomacy().get(VILLAGER_LEAGUE, ILLAGER_EMPIRE, p.w().definitions()).status(),
                "uma queixa sozinha não é guerra na hora");
    }
}
