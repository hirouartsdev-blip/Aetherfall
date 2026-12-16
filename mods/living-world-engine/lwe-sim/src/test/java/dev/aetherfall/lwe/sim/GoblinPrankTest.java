package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.goblin.GoblinLines;
import dev.aetherfall.lwe.sim.goblin.GoblinParty;
import dev.aetherfall.lwe.sim.goblin.GoblinTemper;
import dev.aetherfall.lwe.sim.goblin.HomeClues;
import dev.aetherfall.lwe.sim.goblin.PrankBook;
import dev.aetherfall.lwe.sim.goblin.PrankService;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Travessuras dos Goblins (doc 25): alvo único, casa por pistas, festa a pé, porteiro, comida limitada, save. */
class GoblinPrankTest {
    static final Key BREAD = new Key("minecraft", "bread");
    static final UUID ALICE = UUID.nameUUIDFromBytes("alice".getBytes()), BOB = UUID.nameUUIDFromBytes("bob".getBytes());

    /** Mundo com uma vila Goblin em (0,0), 6 Goblins e pão no estoque. */
    static final class Setup {
        final WorldSim w = Fixtures.world(7);
        final PrankService s = new PrankService(w, new PrankBook());
        final Settlement camp = settlement(w, "Toca", MOSSFANG_CLAN, 0, 0);
        final Set<UUID> online = new HashSet<>(Set.of(ALICE, BOB));
        final PrankService.World world = new PrankService.World() {
            @Override public boolean online(UUID p) { return online.contains(p); }
            @Override public String name(UUID p) { return p.equals(ALICE) ? "Alice" : "Bob"; }
        };
        long now = 1000;

        Setup() {
            w.setCatalog(ItemCatalog.of(Map.of(BREAD, 5)));
            for (int i = 0; i < 6; i++) resident(w, camp, "Goblin " + i, GOBLIN);
            w.stockIn(camp, BREAD, 20, StockReason.ADMIN, 0);
            w.addAwayCheck(s.awayCheck());
            // Sem sorteios nos testes: festa e alvo só por comando.
            s.setConfig(new PrankService.Config(true, false, 0, 0, 3 * 24000L, 2000, 300, 3, 4, 1, 320, 3.5));
        }

        /** Casa de Alice a 150 blocos: cama, baú e bancada. */
        void aliceHome() {
            Location bed = at(150, 0);
            s.clue(ALICE, bed, HomeClues.Kind.BED, now);
            s.clue(ALICE, at(152, 2), HomeClues.Kind.CHEST, now);
            s.clue(ALICE, at(149, 3), HomeClues.Kind.STATION, now);
            s.clue(ALICE, at(151, 1), HomeClues.Kind.BED, now);
        }

        /** Roda até a festa chegar na fase (no máximo {@code max} ticks); devolve os ticks gastos. */
        long until(GoblinParty.Phase phase, long max) {
            long t = 0;
            while (t < max && s.party().map(GoblinParty::phase).orElse(null) != phase) {
                now += 20;
                t += 20;
                s.tick(world, now);
            }
            assertEquals(phase, s.party().orElseThrow().phase());
            return t;
        }

        void run(long ticks) {
            for (long t = 0; t < ticks; t += 20) {
                now += 20;
                s.tick(world, now);
            }
        }
    }

    @Test
    void homeNeedsSeveralKindsOfClues() {
        Setup st = new Setup();
        // Só portas abertas: não basta.
        for (int i = 0; i < 20; i++) st.s.clue(ALICE, at(150, 0), HomeClues.Kind.DOOR, st.now);
        assertTrue(st.s.home(ALICE, st.now).isEmpty(), "só porta não é casa");
        st.s.clue(ALICE, at(150, 0), HomeClues.Kind.BED, st.now);
        st.s.clue(ALICE, at(151, 1), HomeClues.Kind.BED, st.now);
        assertTrue(st.s.home(ALICE, st.now).isPresent(), "cama + portas: é casa");
        // A cama é o ponto da casa.
        assertEquals(151, st.s.home(ALICE, st.now).get().anchor().x(), 0.01);
        // Uma mina longe não puxa a casa.
        for (int i = 0; i < 30; i++) st.s.clue(ALICE, at(600, 600), HomeClues.Kind.LINGER, st.now);
        assertEquals(151, st.s.home(ALICE, st.now).get().anchor().x(), 0.01);
    }

    @Test
    void cluesFadeWithTime() {
        Setup st = new Setup();
        st.aliceHome();
        assertTrue(st.s.home(ALICE, st.now).isPresent());
        assertTrue(st.s.home(ALICE, st.now + 24000L * 60).isEmpty(), "60 dias sem pista: casa esquecida");
    }

    @Test
    void onlyOneTargetAndItNeverSwitchesByItself() {
        Setup st = new Setup();
        assertTrue(st.s.setTarget(ALICE, "Alice", true, st.now).ok());
        assertFalse(st.s.setTarget(BOB, "Bob", true, st.now).ok(), "segundo alvo recusado");
        assertEquals(ALICE, st.s.book().target().orElseThrow().player());
        // Offline: pausa, mas continua sendo o alvo.
        st.online.remove(ALICE);
        st.run(100);
        assertEquals(PrankBook.TargetState.PAUSED, st.s.book().target().orElseThrow().state());
        assertEquals(ALICE, st.s.book().target().orElseThrow().player());
        st.online.add(ALICE);
        st.run(40);
        assertEquals(PrankBook.TargetState.ACTIVE, st.s.book().target().orElseThrow().state());
        // Festa para outro jogador também é recusada.
        st.s.clue(BOB, at(-100, 0), HomeClues.Kind.BED, st.now);
        st.s.clue(BOB, at(-100, 0), HomeClues.Kind.BED, st.now);
        st.s.clue(BOB, at(-100, 0), HomeClues.Kind.CHEST, st.now);
        assertFalse(st.s.start(BOB, "Bob", true, GoblinParty.Kind.PARTY, true, st.now).ok());
        assertTrue(st.s.clearTarget(st.now).ok());
        assertTrue(st.s.book().target().isEmpty());
    }

    @Test
    void noPartyWithoutKnownHome() {
        Setup st = new Setup();
        var r = st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PARTY, false, st.now);
        assertFalse(r.ok());
        assertTrue(r.message().contains("não sabem onde"), r.message());
    }

    @Test
    void scoutGoesAndComesBackThenTheGroupWalksAndPicksADoorman() {
        Setup st = new Setup();
        st.aliceHome();
        var r = st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PARTY, false, st.now);
        assertTrue(r.ok(), r.message());
        GoblinParty p = st.s.party().orElseThrow();
        assertEquals(GoblinParty.Phase.SCOUT_OUT, p.phase());
        assertEquals(4, p.members().size());
        assertEquals(ALICE, st.s.book().target().orElseThrow().player(), "quem recebe a festa vira o alvo");
        UUID scout = p.scout().orElseThrow();
        Persona scoutP = st.w.personas().get(scout).orElseThrow();
        // Ninguém some e aparece: a cada segundo o batedor anda no máximo 3,5 blocos.
        Location before = scoutP.location();
        st.run(20);
        assertTrue(before.horizontalDistance(scoutP.location()) <= 3.5 + 1e-6);
        // Os outros esperam na vila enquanto o batedor vai.
        UUID other = p.members().stream().filter(id -> !id.equals(scout)).findFirst().orElseThrow();
        assertTrue(st.w.personas().get(other).orElseThrow().location().horizontalDistance(st.camp.center()) < 1);
        long out = st.until(GoblinParty.Phase.SCOUT_WATCH, 20 * 120);
        assertTrue(out >= 20 * 35, "136 blocos a pé levam mais de 35 s: " + out);
        st.until(GoblinParty.Phase.SCOUT_BACK, 20 * 40);
        st.until(GoblinParty.Phase.PLAN, 20 * 60);
        // Comida: 1 pão por Goblin, tirado do estoque, e esse é o limite.
        assertEquals(4, p.foodLimit());
        assertEquals(16, st.camp.stockpile().count(BREAD));
        st.until(GoblinParty.Phase.MARCH, 20 * 30);
        long march = st.until(GoblinParty.Phase.PARTY, 20 * 80);
        assertTrue(march >= 20 * 30, "a caminhada leva tempo: " + march);
        assertTrue(p.doorman().isPresent());
        assertNotEquals(scout, p.doorman().get(), "o batedor não fica na porta quando há outros");
        // Comer: no máximo o limite.
        int ate = 0;
        for (int i = 0; i < 10; i++) if (p.eatOne()) ate++;
        assertEquals(4, ate);
    }

    @Test
    void doormanTrickedWalksHomeAndTheOthersPickANewOne() {
        Setup st = new Setup();
        st.aliceHome();
        assertTrue(st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PARTY, true, st.now).ok());
        GoblinParty p = st.s.party().orElseThrow();
        st.until(GoblinParty.Phase.PARTY, 20 * 80);
        UUID doorman = p.doorman().orElseThrow();
        assertTrue(st.s.doormanLeaves(doorman, st.now));
        assertTrue(p.doorman().isEmpty());
        assertTrue(p.walkingHome().contains(doorman));
        assertFalse(p.members().contains(doorman));
        // Ainda discutindo.
        st.run(100);
        assertTrue(p.doorman().isEmpty());
        st.run(PrankService.DOOR_ARGUE_TICKS);
        assertTrue(p.doorman().isPresent(), "alguém assumiu a porta");
        assertNotEquals(doorman, p.doorman().get());
        // O enganado anda até a vila (a pé) e sai da lista.
        st.run(20 * 60);
        assertFalse(p.walkingHome().contains(doorman));
        assertTrue(st.w.personas().get(doorman).orElseThrow().location().horizontalDistance(st.camp.center()) <= st.camp.radius());
    }

    @Test
    void partyEndsWhenOwnerLogsOffAndLeftoversGoBackToStock() {
        Setup st = new Setup();
        st.aliceHome();
        assertTrue(st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PARTY, true, st.now).ok());
        GoblinParty p = st.s.party().orElseThrow();
        st.until(GoblinParty.Phase.PARTY, 20 * 80);
        assertTrue(p.eatOne());
        // O goblin come de verdade (o lado do jogo tira do inventário dele).
        Persona eater = st.w.personas().get(p.members().get(0)).orElseThrow();
        eater.inventory().remove(BREAD, 1);
        st.online.remove(ALICE);
        st.run(20);
        assertEquals(GoblinParty.Phase.LEAVING, p.phase());
        assertTrue(p.endReason().contains("saiu"), p.endReason());
        st.run(20 * 80);
        assertTrue(st.s.party().isEmpty(), "chegaram em casa");
        // 4 pães saíram, 1 foi comido, 3 voltaram.
        assertEquals(19, st.camp.stockpile().count(BREAD));
        assertTrue(st.s.book().lastParty(ALICE).isPresent());
        for (UUID id : st.camp.residentList()) assertFalse(st.w.isAway(id));
    }

    @Test
    void membersCountAsAwaySoNoOtherJobTakesThem() {
        Setup st = new Setup();
        st.aliceHome();
        assertTrue(st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PRANK, true, st.now).ok());
        GoblinParty p = st.s.party().orElseThrow();
        assertTrue(p.members().size() <= 2);
        for (UUID id : p.members()) assertTrue(st.w.isAway(id));
        st.until(GoblinParty.Phase.PRANK, 20 * 80);
        st.run(400);
        assertEquals(GoblinParty.Phase.LEAVING, p.phase());
    }

    @Test
    void stopEndsAndSecondPartyIsRefusedWhileOneRuns() {
        Setup st = new Setup();
        st.aliceHome();
        assertTrue(st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PARTY, false, st.now).ok());
        assertFalse(st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PARTY, false, st.now).ok());
        assertTrue(st.s.stop(st.now).ok());
        assertEquals(GoblinParty.Phase.LEAVING, st.s.party().orElseThrow().phase());
    }

    @Test
    void savesAndLoadsWithThePartyInTheMiddle() {
        Setup st = new Setup();
        st.aliceHome();
        st.s.start(ALICE, "Alice", true, GoblinParty.Kind.PARTY, true, st.now);
        st.run(20 * 80);
        var json = PrankBook.CODEC.encodeStart(JsonOps.INSTANCE, st.s.book()).getOrThrow();
        PrankBook back = PrankBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(st.s.book().target(), back.target());
        GoblinParty a = st.s.party().orElseThrow(), b = back.party().orElseThrow();
        assertEquals(a.phase(), b.phase());
        assertEquals(a.members(), b.members());
        assertEquals(a.doorman(), b.doorman());
        assertEquals(a.foodLimit(), b.foodLimit());
        assertTrue(back.cluesIfAny(ALICE).orElseThrow().home(st.now).isPresent());
        // Save vazio (versão antiga sem nada) carrega.
        assertTrue(PrankBook.CODEC.parse(JsonOps.INSTANCE, PrankBook.CODEC.encodeStart(JsonOps.INSTANCE, new PrankBook()).getOrThrow()).isSuccess());
    }

    @Test
    void everyTemperHasLinesForEverySituation() {
        UUID id = UUID.randomUUID();
        for (GoblinLines.When w : GoblinLines.When.values())
            for (GoblinTemper t : GoblinTemper.values()) {
                assertFalse(GoblinLines.all(w, t).isEmpty());
                String l = GoblinLines.pick(w, t, id, 12345);
                assertFalse(l.isBlank());
                assertFalse(l.contains("{") || l.contains("TODO"), l);
            }
    }

    @Test
    void tempersVaryAmongGoblins() {
        Setup st = new Setup();
        Set<GoblinTemper> seen = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            Persona p = resident(st.w, st.camp, "G" + i, GOBLIN);
            seen.add(GoblinTemper.of(p.id(), p.personality()));
            assertEquals(GoblinTemper.of(p.id(), p.personality()), GoblinTemper.of(p.id(), p.personality()), "sempre o mesmo jeito");
        }
        assertTrue(seen.size() >= 3, "jeitos variados: " + seen);
    }
}
