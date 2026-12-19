package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.life.LifeBook;
import dev.aetherfall.lwe.sim.life.Routine;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.LifeService;
import dev.aetherfall.lwe.sim.world.SimEvents;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.VillageTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Vida das famílias (itens 2.2 e 2.4): túmulo e luto, casal, criança, mudança por fome, refugiados, festa. */
class FamilyLifeTest {
    static final long DAY = SimTime.TICKS_PER_DAY;

    @Test
    void aDeathLeavesAGraveAndPeopleInMourning() {
        WorldSim w = VillageTest.world(1);
        Settlement s = village(w, 4, 0);
        List<SimEvents.Funeral> funerals = new ArrayList<>();
        w.bus().subscribe(SimEvents.Funeral.class, funerals::add);
        Persona dead = w.personas().get(s.residentList().get(0)).orElseThrow();
        w.killPersona(dead, 5 * DAY);
        assertEquals(1, funerals.size(), "teve enterro");
        var graves = w.life().book().gravesOf(s.id());
        assertEquals(1, graves.size());
        assertEquals(dead.name(), graves.get(0).name());
        assertFalse(graves.get(0).placed(), "a lápide vai ao mundo depois, pelo lado do jogo");
        long mourners = s.residentList().stream().filter(id -> w.life().mourning(id, 5 * DAY + 1)).count();
        assertEquals(2, mourners, "dois amigos ficam de luto");
        assertEquals(0, s.residentList().stream().filter(id -> w.life().mourning(id, 5 * DAY + LifeService.MOURNING_DAYS * DAY + 1)).count(),
                "o luto passa");
    }

    @Test
    void aCoupleHasAChildWhoGrowsUpAndGetsAJob() {
        WorldSim w = VillageTest.world(2);
        Settlement s = village(w, 2, 0);
        built(s, HOUSE, 3);
        List<SimEvents.Born> born = new ArrayList<>();
        w.bus().subscribe(SimEvents.Born.class, born::add);
        SplittableRandom r = new SplittableRandom(7);
        long day = 1;
        for (; day < 40 && born.isEmpty(); day++) w.life().day(s, day * DAY, r);
        assertEquals(1, w.life().book().couples().size(), "os dois viraram casal");
        assertFalse(born.isEmpty(), "nasceu uma criança");
        Persona kid = w.personas().get(born.get(0).child()).orElseThrow();
        long bornAt = kid.bornTick();
        assertTrue(w.life().isChild(kid, bornAt + DAY));
        assertTrue(kid.profession().isEmpty(), "criança não tem profissão");
        assertTrue(s.residentList().contains(kid.id()));
        assertTrue(w.life().book().festivalOn(s.id(), w.life().book().couples().get(0).since() / DAY + 1).isPresent(),
                "o casamento marcou festa");
        long grown = bornAt + (LifeService.GROW_DAYS + 1) * DAY;
        w.life().day(s, grown, r);
        assertFalse(w.life().isChild(kid, grown));
        assertTrue(kid.profession().isPresent(), "cresceu e ganhou profissão");
        assertFalse(w.professionOf(kid).orElseThrow().armed(), "a primeira profissão não é de guarda");
    }

    @Test
    void hungerSendsPeopleWalkingToAFriendlyVillage() {
        WorldSim w = VillageTest.world(3);
        Settlement poor = settlement(w, "Pobre", MERCHANT_GUILD, 0, 0);
        for (int i = 0; i < 3; i++) w.assignProfession(resident(w, poor, "p" + i, VILLAGER), GATHERER);
        Settlement rich = settlement(w, "Rica", MERCHANT_GUILD, 500, 0);
        built(rich, HOUSE, 2);
        w.stockIn(rich, BREAD, 300, StockReason.ADMIN, 0);
        List<SimEvents.Migrated> moved = new ArrayList<>();
        w.bus().subscribe(SimEvents.Migrated.class, moved::add);
        w.life().day(poor, DAY, new SplittableRandom(1));
        assertEquals(1, moved.size(), "um morador foi embora por fome");
        UUID who = moved.get(0).persona();
        assertTrue(w.isAway(who), "está no caminho");
        assertFalse(poor.residentList().contains(who));
        assertFalse(rich.residentList().contains(who), "ainda não chegou");
        LifeBook.Migration m = w.life().book().migrationOf(who).orElseThrow();
        assertTrue(m.arrives() > DAY, "leva tempo andando 500 blocos");
        w.life().hour(m.arrives());
        assertTrue(rich.residentList().contains(who), "chegou e mora na vila nova");
        assertFalse(w.isAway(who));
    }

    @Test
    void aBeatenVillageSendsItsSurvivorsAsRefugees() {
        WorldSim w = VillageTest.world(4);
        Settlement hit = settlement(w, "Atacada", MERCHANT_GUILD, 0, 0);
        for (int i = 0; i < 2; i++) resident(w, hit, "s" + i, VILLAGER);
        Settlement safe = settlement(w, "Abrigo", MERCHANT_GUILD, 800, 0);
        built(safe, HOUSE, 2);
        w.bus().publish(new SimEvents.BattleFought(10, UUID.randomUUID(), UUID.randomUUID(), hit.id(), true, 0, 3, false, 20));
        assertEquals(2, w.life().book().migrations().size(), "os dois sobreviventes saíram");
        assertTrue(w.life().book().migrations().stream().allMatch(m -> m.why().equals("refugiado") && m.to().equals(safe.id())));
    }

    @Test
    void onFestivalDaysWorkEndsAtThreeExceptForGuards() {
        WorldSim w = VillageTest.world(5);
        Settlement s = village(w, 1, 1);
        Persona worker = null, guard = null;
        for (UUID id : s.residentList()) {
            Persona p = w.personas().get(id).orElseThrow();
            if (w.professionOf(p).orElseThrow().armed()) guard = p; else worker = p;
        }
        long day = 10;
        // Um dia que não é de feira para esta vila, e uma hora de trabalho depois das 15h.
        while (w.life().marketDay(s, day * DAY)) day++;
        long t = day * DAY;
        while (Routine.hourOf(t % DAY) != 16) t += 100;
        assertEquals(Activity.WORK, w.activityOf(worker, t), "dia comum: trabalha");
        w.life().book().festival(s.id(), day, "teste");
        assertEquals(Activity.LEISURE, w.activityOf(worker, t), "festa: larga o trabalho");
        assertEquals(Activity.WORK, w.activityOf(guard, t), "o guarda continua de guarda");
        int markets = 0;
        for (long d = 0; d < 14; d++) if (w.life().marketDay(s, d * DAY)) markets++;
        assertEquals(2, markets, "feira uma vez por semana");
    }

    /**
     * Feira (pedido do dono): no dia de feira, a vila amiga manda um mercador (caravana com burro de carga); ele chega
     * antes das 15h, fica na praça até as 21h e só então volta. Uma caravana por feira.
     */
    @Test
    void aMerchantComesToTheFairStaysUntilEveningAndGoesHome() {
        var p = CaravanTest.pair(11);
        WorldSim w = p.w();
        long day = 1;
        while (!w.life().marketDay(p.town(), day * DAY)) day++;
        long start = day * DAY;
        List<SimEvents.FairMerchant> merchants = new ArrayList<>();
        w.bus().subscribe(SimEvents.FairMerchant.class, merchants::add);
        w.life().day(p.town(), start, new SplittableRandom(1));
        assertEquals(1, merchants.size(), "um mercador saiu para a feira");
        w.life().day(p.town(), start, new SplittableRandom(2));
        assertEquals(1, merchants.size(), "só um por feira");
        var c = w.caravans().book().all().iterator().next();
        assertEquals(p.quarry().id(), c.home(), "veio da vila amiga");
        // 450 blocos a 90 por hora: chega em umas 5 horas (antes das 15h, que é 9.000 ticks depois das 6h).
        CaravanTest.travel(w, start + 200, start + 9000);
        assertTrue(w.life().atFair(c), "chegou e está na banca antes das 15h");
        var stall = c.position();
        CaravanTest.travel(w, start + 9200, start + 14800);
        assertTrue(w.life().atFair(c), "ainda na praça às 20h");
        assertTrue(c.position().horizontalDistance(stall) < 1, "não saiu do lugar");
        CaravanTest.travel(w, start + 15000, start + 26000);
        assertFalse(w.caravans().book().all().contains(c), "depois das 21h voltou para casa");
    }

    /** Vila antiga adotada: as camas e casas que o jogo já tinha contam para a vila (e vão no save). */
    @Test
    void anAdoptedVillageCountsTheBedsAndHousesItAlreadyHad() {
        WorldSim w = VillageTest.world(12);
        Settlement s = village(w, 3, 0);
        assertEquals(0, w.villages().beds(s));
        w.life().book().adopt(new LifeBook.Adopted(s.id(), 42L, 7, 4, 0));
        assertEquals(7, w.villages().beds(s), "as camas das casas antigas contam");
        assertFalse(w.villages().check(s, dev.aetherfall.lwe.sim.settlement.SettlementTier.HAMLET).missing().stream()
                .anyMatch(m -> m.contains("casas")), "as casas antigas contam para o nível");
        UUID native0 = s.residentList().get(0), entity = UUID.randomUUID();
        w.life().book().addNative(native0, entity);
        var json = LifeBook.CODEC.encodeStart(JsonOps.INSTANCE, w.life().book()).getOrThrow();
        LifeBook back = LifeBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(back.structureAdopted(42L));
        assertEquals(Optional.of(native0), back.personaOfEntity(entity), "o villager do jogo continua ligado à Persona");
        // Nativo não vai minerar (o corpo dele é o villager do jogo, que não sai da vila).
        w.killPersona(w.personas().get(native0).orElseThrow(), 10);
        assertFalse(w.life().book().isNative(native0), "morreu: deixa de ser nativo");
    }

    @Test
    void theLifeBookSurvivesSaveAndLoad() {
        LifeBook b = new LifeBook();
        UUID a = UUID.randomUUID(), c = UUID.randomUUID(), kid = UUID.randomUUID(), s = UUID.randomUUID();
        b.addGrave(UUID.randomUUID(), "Velho", VILLAGER, Optional.of(Key.lwe("farmer")), s, 100);
        b.placeGrave(b.graves().get(0).persona(), 1, 64, 2);
        b.marry(a, c, 50);
        b.addChild(kid, a, c);
        b.mourn(a, 999);
        b.migrate(new LifeBook.Migration(c, s, UUID.randomUUID(), 1, 2, "fome"));
        b.festival(s, 3, "casamento");
        var json = LifeBook.CODEC.encodeStart(JsonOps.INSTANCE, b).getOrThrow();
        LifeBook back = LifeBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(back.graves().get(0).placed());
        assertEquals(64, back.graves().get(0).y());
        assertTrue(back.coupleOf(a).isPresent());
        assertEquals(List.of(kid), back.childrenOf(c));
        assertTrue(back.mourning(a, 500));
        assertTrue(back.migrationOf(c).isPresent());
        assertTrue(back.festivalOn(s, 3).isPresent());
        // Save antigo sem o caderno: carrega vazio.
        assertTrue(LifeBook.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).getOrThrow().graves().isEmpty());
    }
}
