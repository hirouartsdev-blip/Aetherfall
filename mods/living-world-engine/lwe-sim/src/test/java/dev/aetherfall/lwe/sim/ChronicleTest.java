package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.chronicle.ChronicleEntry;
import dev.aetherfall.lwe.sim.chronicle.ChronicleService;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Crônica do mundo: registro, observador, viagem das notícias e o que o NPC conta ao jogador. */
class ChronicleTest {
    static final long DAY = SimTime.TICKS_PER_DAY;

    @Test
    void observerIsSilentOnFirstPassThenSeesChanges() {
        WorldSim w = world(1);
        Settlement a = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        resident(w, a, "Ana", VILLAGER);
        ChronicleService c = w.chronicle();
        c.observe(0);
        assertEquals(0, c.book().size(), "na primeira passada só anota o estado, sem notícia");

        Settlement b = settlement(w, "Pedra", MERCHANT_GUILD, 500, 0);
        resident(w, b, "Beto", VILLAGER);
        a.setTier(SettlementTier.HAMLET);
        c.observe(100);
        List<ChronicleEntry> all = List.copyOf(c.book().entries());
        assertTrue(all.stream().anyMatch(e -> e.kind() == NewsKind.FOUNDED && e.text().contains("Pedra")), all.toString());
        assertTrue(all.stream().anyMatch(e -> e.kind() == NewsKind.TIER_UP && e.text().contains("Vale")
                && e.text().contains("aldeia")), all.toString());

        // (sem comida nos testes, a crônica anota "falta comida": isso não conta como mudança da vila)
        long before = c.book().entries().stream().filter(e -> e.kind() != NewsKind.FAMINE).count();
        c.observe(200);
        assertEquals(before, c.book().entries().stream().filter(e -> e.kind() != NewsKind.FAMINE).count(), "nada mudou: nada novo");
    }

    @Test
    void leaderDeathAndSuccessionAreRecorded() {
        WorldSim w = world(2);
        Settlement a = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Persona chief = resident(w, a, "Chefe Ana", VILLAGER);
        Persona next = resident(w, a, "Beto", VILLAGER);
        a.setLeader(Optional.of(chief.id()));
        w.chronicle().observe(0);
        w.killPersona(chief, 10);
        a.setLeader(Optional.of(next.id()));
        w.chronicle().observe(20);
        var texts = w.chronicle().book().entries().stream().map(ChronicleEntry::text).toList();
        assertTrue(texts.stream().anyMatch(t -> t.contains("Chefe Ana") && t.contains("morreu")), texts.toString());
        assertTrue(texts.stream().anyMatch(t -> t.contains("Beto agora lidera Vale")), texts.toString());
    }

    @Test
    void newsTravelsWithDelayAndOnlyAsFarAsItMatters() {
        WorldSim w = world(3);
        Settlement a = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Settlement b = settlement(w, "Ponte", MERCHANT_GUILD, 1200, 0);
        Settlement far = settlement(w, "Longe", MERCHANT_GUILD, 5000, 0);
        ChronicleService c = w.chronicle();
        ChronicleEntry small = c.record(NewsKind.BUILT, a.id(), "Uma nova casa ficou pronta em Vale.", 1, 0);
        ChronicleEntry big = c.record(NewsKind.ATTACKED, a.id(), "Vale foi atacada.", 3, 0);
        assertTrue(c.book().knows(a.id(), big.id()), "o próprio povoado sabe na hora");

        c.spread(DAY / 8);
        assertFalse(c.book().knows(b.id(), big.id()), "ninguém chegou ainda");

        c.spread(2 * DAY);
        assertTrue(c.book().knows(b.id(), big.id()), "1200 blocos: chega em pouco mais de um dia");
        assertFalse(c.book().knows(b.id(), small.id()), "notícia pequena só chega aos vizinhos (700 blocos)");
        long learned = c.book().learnedAt(b.id(), big.id()).orElseThrow();
        assertTrue(learned > DAY && learned < 2 * DAY, "ficou sabendo na hora da chegada, não na hora da passada: " + learned);

        c.spread(4 * DAY);
        assertFalse(c.book().knows(far.id(), big.id()), "5000 blocos ainda não deu tempo");
        c.spread(6 * DAY);
        assertTrue(c.book().knows(far.id(), big.id()), "notícia grande atravessa a região");
    }

    @Test
    void npcTellsOnlyWhatHisVillageKnowsAndDoesNotRepeat() {
        WorldSim w = world(4);
        Settlement a = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Settlement b = settlement(w, "Ponte", MERCHANT_GUILD, 400, 0);
        ChronicleService c = w.chronicle();
        c.record(NewsKind.ATTACKED, b.id(), "Ponte foi atacada.", 3, 0);
        c.record(NewsKind.BUILT, b.id(), "Um novo poço ficou pronto em Ponte.", 1, 0);
        c.record(NewsKind.MIGRANTS, a.id(), "Rui veio morar em Vale.", 1, 0);
        UUID player = UUID.randomUUID();
        assertEquals(1, c.tell(a.id(), player, 10, 2).size(), "Vale ainda não sabe do que houve em Ponte");
        c.spread(DAY);
        var told = c.tell(a.id(), player, DAY, 2);
        assertEquals(2, told.size());
        assertTrue(told.get(0).entry().text().contains("atacada"), "o mais importante primeiro");
        assertTrue(c.tell(a.id(), player, DAY, 2).isEmpty(), "não repete o que já contou");
        assertEquals(3, c.tell(a.id(), UUID.randomUUID(), DAY, 5).size(), "outro jogador ouve tudo");
    }

    @Test
    void chronicleSurvivesSaveAndOldSavesLoad() {
        WorldSim w = world(5);
        Settlement a = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Settlement b = settlement(w, "Ponte", MERCHANT_GUILD, 400, 0);
        w.chronicle().observe(0);
        ChronicleEntry e = w.chronicle().record(NewsKind.SHIP_LOST, a.id(), "A nave de Vale caiu.", 0);
        w.chronicle().spread(DAY);
        UUID player = UUID.randomUUID();
        w.chronicle().book().markTold(player, e.id());

        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        WorldSim w2 = new WorldSim(definitions(), w.config(), back, new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        var book = w2.chronicle().book();
        assertEquals(1, book.size());
        assertTrue(book.knows(b.id(), e.id()));
        assertTrue(book.toldTo(player, e.id()));
        assertTrue(book.initialized());
        assertEquals(2, w2.chronicle().record(NewsKind.OTHER, a.id(), "x", 1).id(), "o contador continua");

        // Save antigo, sem o campo "chronicle": carrega com a crônica vazia.
        var obj = json.getAsJsonObject();
        obj.getAsJsonObject("data").remove("chronicle");
        WorldData old = WorldData.CODEC.parse(JsonOps.INSTANCE, obj).getOrThrow();
        WorldSim w3 = new WorldSim(definitions(), w.config(), old, new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        assertEquals(0, w3.chronicle().book().size());
    }

    @Test
    void placesWithoutSettlementReachNearbyVillagesFirst() {
        WorldSim w = world(6);
        Settlement a = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        Settlement b = settlement(w, "Ponte", MERCHANT_GUILD, 1500, 0);
        ChronicleEntry e = w.chronicle().recordAt(NewsKind.SHIP_LOST, at(1450, 0), Optional.empty(),
                "Uma nave caiu perto da Ponte.", 2, 0);
        assertTrue(w.chronicle().book().knows(b.id(), e.id()), "quem estava perto viu");
        assertFalse(w.chronicle().book().knows(a.id(), e.id()));
        w.chronicle().spread(3 * DAY);
        assertTrue(w.chronicle().book().knows(a.id(), e.id()));
    }
}
