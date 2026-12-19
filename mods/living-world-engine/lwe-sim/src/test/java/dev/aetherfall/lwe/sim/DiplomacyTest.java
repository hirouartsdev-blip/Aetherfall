package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.caravan.CaravanBook;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.diplomacy.DiplomacyConfig;
import dev.aetherfall.lwe.sim.diplomacy.DiplomacyEvents;
import dev.aetherfall.lwe.sim.diplomacy.Motive;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.WarTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Ciclo diplomático: guerra rara e com motivo, cansaço, trégua, negociação, paz e aliança. */
class DiplomacyTest {
    static final long DAY = 24_000L;

    record Two(WorldSim w, Settlement camp, Settlement village) {}

    /** Pillagers (povo hostil por natureza) e Villagers, perto, com comida e soldados, SEM guerra declarada. */
    static Two neighbours(long seed) {
        WorldSim w = WarTest.world(seed);
        Settlement camp = settlement(w, "Acampamento", PILLAGER_LEGION, 0, 0);
        Settlement village = settlement(w, "Vila", MERCHANT_GUILD, 300, 0);
        w.stockIn(camp, BREAD, 200, StockReason.ADMIN, 0);
        w.stockIn(village, BREAD, 200, StockReason.ADMIN, 0);
        people(w, camp, ILLAGER, SOLDIER, 12);
        people(w, village, VILLAGER, GUARD, 2);
        people(w, village, VILLAGER, FARMER, 4);
        return new Two(w, camp, village);
    }

    DiplomaticStatus status(WorldSim w) {
        return w.diplomacy().get(ILLAGER_EMPIRE, VILLAGER_LEAGUE, w.definitions()).status();
    }

    @Test
    void hostilePeopleWithFoodDoNotRaidWithoutAWar() {
        Two t = neighbours(1);
        for (int day = 0; day < 30; day++) {
            assertTrue(t.w().war().council(t.camp(), day * DAY).isEmpty(), "atacou sem guerra no dia " + day);
            t.w().diplomacyService().day(day * DAY);
        }
        assertNotEquals(DiplomaticStatus.WAR, status(t.w()), "ninguém tinha motivo");
    }

    @Test
    void hungryHostileCampRaidsAndTheVictimKeepsAGrievance() {
        Two t = neighbours(2);
        t.w().stockOut(t.camp(), BREAD, 200, StockReason.ADMIN, 0);
        t.w().war().setConfig(new dev.aetherfall.lwe.sim.war.WarConfig(true, 640, 3, 0.34f, 1.5f, 0.45f, 0f, 120, 3, 6, 6000, 16));
        var band = java.util.Optional.<dev.aetherfall.lwe.sim.war.Warband>empty();
        for (int day = 0; day < 20 && band.isEmpty(); day++) band = t.w().war().council(t.camp(), day * DAY);
        assertTrue(band.isPresent(), "o acampamento com fome saqueou o vizinho hostil");
        assertNotEquals(DiplomaticStatus.WAR, status(t.w()), "saque por fome não é declaração de guerra");
        for (long tick = 0; tick < 3 * DAY && !t.w().war().book().bands().isEmpty(); tick += 200) t.w().war().advance(tick);
        var bond = t.w().diplomacyService().book().find(ILLAGER_EMPIRE, VILLAGER_LEAGUE).orElseThrow();
        assertTrue(bond.grievances().stream().anyMatch(g -> g.motive() == Motive.RAID && g.by().equals(VILLAGER_LEAGUE)),
                "a Liga guardou a queixa do ataque: " + bond.grievances());
    }

    @Test
    void intensityZeroNeverStartsAWar() {
        Two t = neighbours(3);
        t.w().diplomacyService().setConfig(new DiplomacyConfig(0, 10, 60f, 60f, 12, 3, 2, 60f));
        for (int i = 0; i < 5; i++) t.w().diplomacyService().grieve(VILLAGER_LEAGUE, ILLAGER_EMPIRE, Motive.CARAVAN_ATTACKED, 40, 0);
        for (int day = 1; day < 60; day++) t.w().diplomacyService().day(day * DAY);
        assertNotEquals(DiplomaticStatus.WAR, status(t.w()));
    }

    @Test
    void aWarHasAMotiveTiresBothSidesAndEndsInPeace() {
        Two t = neighbours(4);
        WorldSim w = t.w();
        w.diplomacyService().setConfig(new DiplomacyConfig(3, 10, 60f, 60f, 12, 3, 2, 60f));
        List<Object> events = new ArrayList<>();
        w.bus().subscribe(DiplomacyEvents.WarDeclared.class, events::add);
        w.bus().subscribe(DiplomacyEvents.TruceAgreed.class, events::add);
        w.bus().subscribe(DiplomacyEvents.TalksStarted.class, events::add);
        w.bus().subscribe(DiplomacyEvents.PeaceMade.class, events::add);
        // Atacaram três caravanas da Liga: queixa forte e tensão alta.
        for (int i = 0; i < 3; i++) w.diplomacyService().grieve(VILLAGER_LEAGUE, ILLAGER_EMPIRE, Motive.CARAVAN_ATTACKED, 35, 0);
        int day = 1;
        for (; day < 40 && status(w) != DiplomaticStatus.WAR; day++) w.diplomacyService().day(day * DAY);
        assertEquals(DiplomaticStatus.WAR, status(w), "com queixa forte e intensidade alta, a guerra veio");
        var declared = (DiplomacyEvents.WarDeclared) events.stream().filter(e -> e instanceof DiplomacyEvents.WarDeclared).findFirst().orElseThrow();
        assertEquals(VILLAGER_LEAGUE, declared.by(), "quem tinha a queixa declarou");
        assertEquals(Motive.CARAVAN_ATTACKED, declared.motive(), "o motivo ficou registrado");
        // A guerra gasta comida das vilas.
        int bread = t.village().stockpile().count(BREAD);
        int warDay = day;
        for (; day < warDay + 40 && status(w) != DiplomaticStatus.NEUTRAL; day++) w.diplomacyService().day(day * DAY);
        assertTrue(t.village().stockpile().count(BREAD) < bread, "a guerra gastou comida");
        assertEquals(DiplomaticStatus.NEUTRAL, status(w), "terminou em paz");
        assertTrue(events.stream().anyMatch(e -> e instanceof DiplomacyEvents.TruceAgreed));
        assertTrue(events.stream().anyMatch(e -> e instanceof DiplomacyEvents.TalksStarted));
        assertTrue(events.stream().anyMatch(e -> e instanceof DiplomacyEvents.PeaceMade));
        assertTrue(w.chronicle().book().entries().stream().anyMatch(x -> x.text().contains("fizeram as pazes")), "a paz entrou na crônica");
        // Tempo mínimo de paz: mesmo com queixas novas, não há guerra nos dias seguintes (10 / 3 dias com intensidade 3).
        int peaceDay = day;
        for (int i = 0; i < 3; i++) w.diplomacyService().grieve(VILLAGER_LEAGUE, ILLAGER_EMPIRE, Motive.CARAVAN_ATTACKED, 35, day * DAY);
        for (; day < peaceDay + 3; day++) {
            w.diplomacyService().day(day * DAY);
            assertNotEquals(DiplomaticStatus.WAR, status(w), "guerra logo depois da paz");
        }
    }

    @Test
    void duringTheTruceNobodyRaids() {
        Two t = neighbours(5);
        WorldSim w = t.w();
        w.diplomacyService().declare(ILLAGER_EMPIRE, VILLAGER_LEAGUE, Motive.ADMIN, 0);
        w.diplomacyService().truce(VILLAGER_LEAGUE, ILLAGER_EMPIRE, "teste", 0);
        assertEquals(DiplomaticStatus.TRUCE, status(w));
        for (int day = 0; day < 3; day++) assertTrue(w.war().council(t.camp(), day * DAY).isEmpty());
    }

    @Test
    void afterTheTruceAnEnvoyWalksToTheOtherCapitalToTalkPeace() {
        Two t = neighbours(9);
        WorldSim w = t.w();
        w.diplomacyService().declare(ILLAGER_EMPIRE, VILLAGER_LEAGUE, Motive.ADMIN, 0);
        w.diplomacyService().truce(VILLAGER_LEAGUE, ILLAGER_EMPIRE, "teste", 0);
        List<dev.aetherfall.lwe.sim.caravan.CaravanEvents.EnvoySent> sent = new ArrayList<>();
        w.bus().subscribe(dev.aetherfall.lwe.sim.caravan.CaravanEvents.EnvoySent.class, sent::add);
        int day = 1;
        for (; day <= 3; day++) w.diplomacyService().day(day * DAY);
        assertEquals(1, sent.size(), "saiu um emissário depois de 3 dias de trégua");
        assertEquals("paz", sent.get(0).purpose());
        assertEquals(DiplomaticStatus.TRUCE, status(w), "a negociação só começa quando ele chega");
        assertTrue(w.diplomacyService().envoyOut(ILLAGER_EMPIRE, VILLAGER_LEAGUE));
        // 300 blocos a 90 por hora: chega em umas 4 horas.
        for (long tick = 3 * DAY; tick < 3 * DAY + 6000; tick += 200) w.caravans().advance(tick);
        assertEquals(DiplomaticStatus.NEGOTIATING, status(w), "o emissário chegou e começou a conversa");
    }

    @Test
    void aConqueredVillageChangesHandsAndThoseWhoCannotStayWalkToARefuge() {
        WorldSim w = WarTest.world(10);
        // Como no jogo: a Legião aceita Illagers, Goblins e Ogros, não Villagers.
        w.setDefinitions(WarTest.defsBuilder().faction(new dev.aetherfall.lwe.sim.civ.FactionDef(PILLAGER_LEGION, "Legião Pillager",
                java.util.Optional.of(ILLAGER_EMPIRE), List.of(ILLAGER, GOBLIN, OGRE), List.of(),
                dev.aetherfall.lwe.sim.civ.FactionValues.DEFAULT)).build());
        Settlement village = settlement(w, "Vila Tomada", MERCHANT_GUILD, 300, 0);
        Settlement refuge = settlement(w, "Refúgio", MERCHANT_GUILD, 800, 0);
        people(w, refuge, VILLAGER, FARMER, 2);
        var villagers = people(w, village, VILLAGER, FARMER, 3);
        var goblins = people(w, village, GOBLIN, FARMER, 2);
        // A Legião aceita Goblins, não Villagers.
        assertTrue(w.diplomacyService().conquer(village, PILLAGER_LEGION, 0));
        assertEquals(java.util.Optional.of(PILLAGER_LEGION), village.faction(), "a vila mudou de dono");
        for (var g : goblins) {
            assertEquals(java.util.Optional.of(PILLAGER_LEGION), g.faction(), "os Goblins ficaram, agora da Legião");
            assertTrue(village.residentList().contains(g.id()));
        }
        for (var v : villagers) {
            assertFalse(village.residentList().contains(v.id()), "Villager não pode ser da Legião: foi embora");
            assertTrue(w.isAway(v.id()), "está andando para o refúgio");
        }
        for (long t = 200; t < 12_000; t += 200) w.caravans().advance(t);
        for (var v : villagers) assertEquals(java.util.Optional.of(refuge.id()), v.home(), "mora no refúgio agora");
    }

    @Test
    void aVillageWithArmedDefendersIsNotConquered() {
        WorldSim w = WarTest.world(11);
        Settlement village = settlement(w, "Vila", MERCHANT_GUILD, 300, 0);
        people(w, village, VILLAGER, GUARD, 1);
        people(w, village, VILLAGER, FARMER, 2);
        assertFalse(w.diplomacyService().conquer(village, PILLAGER_LEGION, 0));
        assertEquals(java.util.Optional.of(MERCHANT_GUILD), village.faction());
    }

    @Test
    void tradeAndPeaceBecomeAnAlliance() {
        WorldSim w = WarTest.world(6);
        Settlement a = settlement(w, "Vila", MERCHANT_GUILD, 0, 0);
        Settlement b = settlement(w, "Toca", MOSSFANG_CLAN, 2000, 0);
        people(w, a, VILLAGER, FARMER, 2);
        people(w, b, GOBLIN, FARMER, 2);
        w.diplomacy().set(VILLAGER_LEAGUE, GOBLINOID, DiplomaticStatus.NEUTRAL, 70, 0);
        List<Object> sent = new ArrayList<>();
        w.bus().subscribe(dev.aetherfall.lwe.sim.caravan.CaravanEvents.EnvoySent.class, sent::add);
        for (int day = 1; day < 12; day++) {
            w.diplomacyService().day(day * DAY);
            for (long t = day * DAY; t < (day + 1) * DAY; t += 1000) w.caravans().advance(t);
        }
        assertFalse(sent.isEmpty(), "um emissário levou a proposta de aliança");
        assertEquals(DiplomaticStatus.ALLIED, w.diplomacy().get(VILLAGER_LEAGUE, GOBLINOID, w.definitions()).status());
    }

    @Test
    void touchingLandsRaiseTension() {
        WorldSim w = WarTest.world(7);
        Settlement a = settlement(w, "Vila", MERCHANT_GUILD, 0, 0);
        Settlement b = settlement(w, "Toca", MOSSFANG_CLAN, 100, 0);
        people(w, a, VILLAGER, FARMER, 2);
        people(w, b, GOBLIN, FARMER, 2);
        for (int day = 1; day < 16; day++) w.diplomacyService().day(day * DAY);
        var bond = w.diplomacyService().book().find(VILLAGER_LEAGUE, GOBLINOID).orElseThrow();
        assertTrue(bond.grievances().stream().anyMatch(g -> g.motive() == Motive.TERRITORY));
        assertEquals(DiplomaticStatus.HOSTILE, w.diplomacy().get(VILLAGER_LEAGUE, GOBLINOID, w.definitions()).status(),
                "vizinhos colados demais ficam desconfiados");
    }

    @Test
    void relationsAndCaravansSurviveSaving() {
        Two t = neighbours(8);
        t.w().diplomacyService().grieve(VILLAGER_LEAGUE, ILLAGER_EMPIRE, Motive.CARAVAN_ATTACKED, 30, 5);
        t.w().caravans().book().spill(new CaravanBook.Spill(t.village().id(), t.village().center(),
                java.util.Map.of(BREAD, 3), 10, "monstros"));
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, t.w().data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        WorldSim w2 = new WorldSim(t.w().definitions(), t.w().config(), back, new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        var bond = w2.diplomacyService().book().find(VILLAGER_LEAGUE, ILLAGER_EMPIRE).orElseThrow();
        assertEquals(1, bond.grievances().size());
        assertEquals(1, w2.caravans().book().spills().size());
    }
}
