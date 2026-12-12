package dev.aetherfall.lwe.sim;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.event.DomainEvent;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.*;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.SimEvents;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class LifeTest {
    static final Key BREAD = new Key("minecraft", "bread");
    static final Key LOG = new Key("minecraft", "oak_log");
    static final ItemCatalog FOOD = ItemCatalog.of(Map.of(BREAD, 5));

    /** Roda o agendador do tick {@code from} até {@code to}, de hora em hora (o trabalho de vida roda a cada hora). */
    static long run(WorldSim w, long from, long to) {
        for (long t = from; t <= to; t++) w.scheduler().tick(t, 1_000_000_000L);
        return to;
    }

    static WorldSim wrap(WorldData d) {
        return new WorldSim(definitions(), dev.aetherfall.lwe.sim.world.SimConfig.DEFAULT, d, new dev.aetherfall.lwe.sim.time.BudgetScheduler());
    }

    @Test
    void clockAndScheduleWrapAroundMidnight() {
        assertEquals(6, Routine.hourOf(0));
        assertEquals(0, Routine.hourOf(18_000));
        assertEquals(23, Routine.hourOf(17_000));
        assertEquals(Activity.SLEEP, Schedule.DEFAULT.at(23));
        assertEquals(Activity.SLEEP, Schedule.DEFAULT.at(3), "antes da primeira entrada vale a última do dia anterior");
        assertEquals(Activity.WORK, Schedule.DEFAULT.at(9));
        assertEquals(Activity.WORK, NIGHT_WATCH.at(1));
        assertEquals(Activity.SLEEP, NIGHT_WATCH.at(9));
    }

    @Test
    void scheduleCodecRejectsBadAgendas() {
        assertTrue(Schedule.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonArray()).error().isPresent());
        var dup = com.google.gson.JsonParser.parseString("[{\"from\":6,\"activity\":\"eat\"},{\"from\":6,\"activity\":\"work\"}]");
        assertTrue(Schedule.CODEC.parse(JsonOps.INSTANCE, dup).error().isPresent());
    }

    @Test
    void needsOverrideTheScheduleOnlyWhenItMakesSense() {
        Needs tired = new Needs(0f, 0.9f);
        assertEquals(Activity.SLEEP, Routine.decide(Schedule.DEFAULT, tired, 9, 0, true));
        Needs hungry = new Needs(0.7f, 0f);
        assertEquals(Activity.EAT, Routine.decide(Schedule.DEFAULT, hungry, 9, 0, true));
        assertEquals(Activity.WORK, Routine.decide(Schedule.DEFAULT, hungry, 9, 0, false),
                "sem comida a fome não para o trabalho");
        assertEquals(Activity.SLEEP, Routine.decide(Schedule.DEFAULT, hungry, 23, 0, true), "não acorda para comer");
    }

    @Test
    void inventoryCountsStacksLikeAChest() {
        Inventory inv = new Inventory(2);
        assertEquals(64, inv.add(LOG, 64));
        assertEquals(64, inv.add(BREAD, 100), "o pão ocupa a última pilha livre");
        assertEquals(0, inv.add(LOG, 1));
        assertEquals(2, inv.usedSlots());
        assertEquals(10, inv.remove(BREAD, 10));
        assertEquals(10, inv.room(BREAD));
        Inventory other = new Inventory(1);
        assertEquals(54, inv.transferTo(other, BREAD, 999));
        assertEquals(0, inv.count(BREAD));
        assertEquals(54, other.count(BREAD));
    }

    @Property(tries = 300)
    void inventoryNeverOverflowsOrLosesItems(@ForAll @IntRange(min = 0, max = 6) int slots,
                                             @ForAll("ops") List<int[]> ops) {
        Inventory inv = new Inventory(slots);
        Key[] items = {BREAD, LOG, new Key("minecraft", "cobblestone")};
        long expected = 0;
        for (int[] op : ops) {
            Key item = items[op[0]];
            if (op[1] >= 0) expected += inv.add(item, op[1]);
            else expected -= inv.remove(item, -op[1]);
            assertTrue(inv.usedSlots() <= slots);
            assertEquals(expected, inv.total());
        }
    }

    @net.jqwik.api.Provide
    net.jqwik.api.Arbitrary<List<int[]>> ops() {
        var op = net.jqwik.api.Combinators.combine(
                net.jqwik.api.Arbitraries.integers().between(0, 2),
                net.jqwik.api.Arbitraries.integers().between(-200, 200)).as((a, b) -> new int[]{a, b});
        return op.list().ofMaxSize(40);
    }

    @Test
    void professionComesFromTheSpeciesList() {
        WorldSim w = world(1);
        Settlement camp = settlement(w, "Acampamento", MOSSFANG_CLAN, 0, 0);
        for (int i = 0; i < 20; i++) {
            Persona g = resident(w, camp, "g" + i, GOBLIN);
            assertTrue(g.profession().isPresent());
            assertTrue(List.of(Key.lwe("engineer"), Key.lwe("trader")).contains(g.profession().get()));
            assertEquals(9, g.inventory().slots());
        }
        Persona ogre = resident(w, camp, "ogro", OGRE);
        assertEquals(18, ogre.inventory().slots(), "Ogros carregam mais");
        Persona goblin = resident(w, camp, "x", GOBLIN);
        assertFalse(w.assignProfession(goblin, Key.lwe("warrior")), "Goblins desta definição não são guerreiros");
        assertTrue(w.assignProfession(ogre, Key.lwe("warrior")));
    }

    @Test
    void fedSettlementEatsFromTheStockpileAndNobodyStarves() {
        WorldSim w = world(2);
        w.setCatalog(FOOD);
        Settlement camp = settlement(w, "Acampamento", MOSSFANG_CLAN, 0, 0);
        List<Persona> people = new ArrayList<>();
        for (int i = 0; i < 5; i++) people.add(resident(w, camp, "g" + i, GOBLIN));
        w.stockIn(camp, BREAD, 27 * 64, StockReason.ADMIN, 0);
        int before = camp.stockpile().count(BREAD);
        run(w, 0, 30 * 24_000);
        for (Persona p : people) {
            assertTrue(p.alive());
            assertTrue(p.needs().hunger() <= Needs.HUNGRY + 0.01f, "fome " + p.needs().hunger());
            assertEquals(1f, p.health());
        }
        int eaten = before - camp.stockpile().count(BREAD);
        // NPCs comem bem menos que o jogador: fome em 108 h, pão tira 0,25 => ~0,5 pão por dia cada.
        assertTrue(eaten >= 5 * 30 * 0.3 && eaten <= 5 * 30, "pães comidos em 30 dias por 5 Goblins: " + eaten);
    }

    @Test
    void ownFoodIsEatenBeforeTheStockpile() {
        WorldSim w = world(3);
        w.setCatalog(FOOD);
        Settlement camp = settlement(w, "Acampamento", MOSSFANG_CLAN, 0, 0);
        Persona g = resident(w, camp, "g", GOBLIN);
        g.inventory().add(BREAD, 2);
        w.stockIn(camp, BREAD, 10, StockReason.ADMIN, 0);
        g.needs().setHunger(0.5f);
        w.eat(g, 0);
        assertEquals(0, g.inventory().count(BREAD));
        assertEquals(10, camp.stockpile().count(BREAD));
    }

    @Test
    void withoutFoodTheyStarveToDeath() {
        WorldSim w = world(4);
        w.setCatalog(FOOD);
        Settlement camp = settlement(w, "Acampamento", MOSSFANG_CLAN, 0, 0);
        Persona g = resident(w, camp, "g", GOBLIN);
        List<DomainEvent> events = new ArrayList<>();
        w.bus().subscribe(SimEvents.Starved.class, events::add);
        run(w, 0, 8 * 24_000);
        assertTrue(g.alive(), "oito dias sem comer ainda não matam (fome total só em ~7,5 dias)");
        run(w, 8 * 24_000 + 1, 14 * 24_000);
        assertFalse(g.alive(), "depois de ~4 dias de fome total, morre");
        assertEquals(1, events.size());
    }

    @Test
    void embodiedPersonasEatThroughTheirBodyNotTheAbstractSim() {
        WorldSim w = world(5);
        w.setCatalog(FOOD);
        Settlement camp = settlement(w, "Acampamento", MOSSFANG_CLAN, 0, 0);
        Persona g = resident(w, camp, "g", GOBLIN);
        w.stockIn(camp, BREAD, 64, StockReason.ADMIN, 0);
        w.setEmbodied(id -> id.equals(g.id()));
        run(w, 0, 6 * 24_000);
        assertEquals(64, camp.stockpile().count(BREAD));
        assertTrue(g.needs().hunger() > Needs.HUNGRY, "com corpo, quem come é o corpo, não a simulação distante");
    }

    @Test
    void nightWatchSleepsInTheMorning() {
        WorldSim w = world(6);
        Settlement camp = settlement(w, "Acampamento", MOSSFANG_CLAN, 0, 0);
        Persona ogre = resident(w, camp, "ogro", OGRE);
        assertTrue(w.assignProfession(ogre, Key.lwe("warrior")));
        int shift = Routine.personalShift(ogre.id());
        // dayTime 17.000 = 23h; 4.000 = 10h (mais o deslocamento pessoal, que é de no máximo 1 hora).
        assertEquals(Activity.WORK, w.activityOf(ogre, 17_000 + shift * 1000L));
        assertEquals(Activity.SLEEP, w.activityOf(ogre, 4_000 + shift * 1000L));
    }

    @Test
    void lifeStateSurvivesSaveAndOldSavesStillLoad() {
        WorldSim w = world(7);
        Settlement camp = settlement(w, "Acampamento", MOSSFANG_CLAN, 0, 0);
        Persona g = resident(w, camp, "g", GOBLIN);
        g.inventory().add(LOG, 12);
        g.needs().setHunger(0.4f);
        w.stockIn(camp, BREAD, 30, StockReason.ADMIN, 0);
        JsonElement saved = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        Persona g2 = wrap(back).personas().get(g.id()).orElseThrow();
        assertEquals(12, g2.inventory().count(LOG));
        assertEquals(0.4f, g2.needs().hunger(), 1e-6);
        assertEquals(30, wrap(back).communities().settlement(camp.id()).orElseThrow().stockpile().count(BREAD));

        // Save da Fase 2: sem inventário, necessidades nem estoque.
        JsonObject old = saved.deepCopy().getAsJsonObject();
        JsonObject data = old.getAsJsonObject("data");
        for (JsonElement p : data.getAsJsonArray("personas")) {
            p.getAsJsonObject().remove("inventory");
            p.getAsJsonObject().remove("needs");
        }
        stripKeys(old, "stockpile", "ledger");
        String oldText = old.toString();
        assertFalse(oldText.contains("stockpile"), "o teste precisa simular um save sem estoque");
        WorldData legacy = WorldData.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(oldText)).getOrThrow();
        Persona g3 = wrap(legacy).personas().get(g.id()).orElseThrow();
        assertTrue(g3.inventory().isEmpty());
        assertEquals(0f, g3.needs().hunger());
        assertEquals(Settlement.DEFAULT_STOCKPILE_SLOTS, wrap(legacy).communities().settlement(camp.id()).orElseThrow().stockpile().slots());
    }

    /** Remove as chaves em qualquer nível do JSON (simula um save de antes delas existirem). */
    static void stripKeys(JsonElement e, String... keys) {
        if (e.isJsonObject()) {
            for (String k : keys) e.getAsJsonObject().remove(k);
            for (var entry : e.getAsJsonObject().entrySet()) stripKeys(entry.getValue(), keys);
        } else if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) stripKeys(x, keys);
        }
    }
}
