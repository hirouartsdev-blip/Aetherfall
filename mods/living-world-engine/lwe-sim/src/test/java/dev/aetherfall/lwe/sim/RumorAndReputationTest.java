package dev.aetherfall.lwe.sim;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.reputation.Decree;
import dev.aetherfall.lwe.sim.rumor.Courier;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.settlement.Group;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.SimConfig;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class RumorAndReputationTest {
    static final UUID PLAYER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final Subject PLAYER = Subject.player(PLAYER_ID);
    static final long DAY = SimTime.TICKS_PER_DAY;

    static List<Persona> populate(WorldSim w, Settlement s, int n) {
        List<Persona> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(resident(w, s, s.name() + "-" + i, GOBLIN));
        return out;
    }

    static Rumor attack(WorldSim w, Persona victim, Settlement s, long tick) {
        return new Rumor(UUID.nameUUIDFromBytes(("ataque" + tick).getBytes()), Deed.ATTACKED_COMMUNITY, PLAYER,
                Subject.settlement(s.id()), victim.faction(), Optional.of(s.id()), tick, Optional.of(s.center()), 1f);
    }

    @Test
    void newsOnlyArrivesWithTravelTime() {
        WorldSim w = world(3);
        Settlement a = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        Settlement b = settlement(w, "Colina", MOSSFANG_CLAN, 2000, 0);
        List<Persona> inA = populate(w, a, 6);
        List<Persona> inB = populate(w, b, 6);
        Rumor r = w.witness(attack(w, inA.get(0), a, 100), inA.subList(0, 2), 100);

        // Um comerciante sai de A em direção a B a 0,2 bloco por tick: 10.000 ticks de viagem.
        Persona trader = inA.get(1);
        Courier c = w.dispatchCourier(Courier.Kind.TRADER, a, b, 200, 0.2, Optional.of(trader));
        assertEquals(200 + 10_000, c.arrive());

        for (long t = 200; t < c.arrive(); t += 20) {
            w.deliverCouriers(t);
            w.gossipIn(b, t);
        }
        assertTrue(inB.stream().noneMatch(p -> w.rumors().knows(p.id(), r.id())), "antes da chegada, B não sabe de nada");
        assertTrue(w.reputation().community(b.id(), PLAYER, c.arrive() - 1).isUnknown());

        w.deliverCouriers(c.arrive());
        long knowing = inB.stream().filter(p -> w.rumors().knows(p.id(), r.id())).count();
        assertTrue(knowing >= 1 && knowing <= w.config().courierAudience(), "só quem ouviu o comerciante sabe: " + knowing);
        inB.stream().filter(p -> w.rumors().knows(p.id(), r.id())).forEach(p -> {
            var k = w.rumors().knowledge(p.id(), r.id()).orElseThrow();
            assertTrue(k.hops() >= 1 && k.fidelity() < 1f, "chegou recontado e menos fiel");
        });
        assertTrue(w.reputation().community(b.id(), PLAYER, c.arrive()).resentment() > 0);
        assertEquals(b.center(), trader.location(), "o comerciante está em B agora");
    }

    @Test
    void interceptedOrDeadCourierDeliversNothing() {
        WorldSim w = world(4);
        Settlement a = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        Settlement b = settlement(w, "Colina", MOSSFANG_CLAN, 1000, 0);
        List<Persona> inA = populate(w, a, 3);
        List<Persona> inB = populate(w, b, 3);
        Rumor r = w.witness(attack(w, inA.get(0), a, 0), inA, 0);
        Courier messenger = w.dispatchCourier(Courier.Kind.MESSENGER, a, b, 0, 1, Optional.of(inA.get(2)));
        w.killPersona(inA.get(2), 50);
        w.deliverCouriers(messenger.arrive());
        Courier other = w.dispatchCourier(Courier.Kind.TRAVELER, a, b, 0, 1, Optional.empty());
        assertTrue(w.intercept(other.id(), 10));
        w.deliverCouriers(other.arrive());
        assertTrue(inB.stream().noneMatch(p -> w.rumors().knows(p.id(), r.id())));
    }

    @Test
    void noSurvivingWitnessMeansNobodyKnows() {
        WorldSim w = world(5);
        Settlement a = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        List<Persona> inA = populate(w, a, 4);
        Rumor r = w.witness(attack(w, inA.get(0), a, 0), inA.subList(0, 1), 0);
        w.killPersona(inA.get(0), 10);
        for (int d = 0; d < 5; d++) w.gossipIn(a, d * DAY + 1);
        assertTrue(inA.stream().noneMatch(p -> w.rumors().knows(p.id(), r.id())));
        w.rumors().collectGarbage();
        assertTrue(w.rumors().rumor(r.id()).isEmpty(), "o fato se perdeu com a testemunha");
    }

    @Test
    void gossipSpreadsGraduallyAndLosesFidelity() {
        WorldSim w = world(6);
        Settlement a = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        List<Persona> inA = populate(w, a, 30);
        Rumor r = w.witness(attack(w, inA.get(0), a, 0), inA.subList(0, 1), 0);
        long day1 = 0;
        w.gossipIn(a, DAY);
        day1 = inA.stream().filter(p -> w.rumors().knows(p.id(), r.id())).count();
        assertTrue(day1 <= 2, "num dia, uma testemunha conta para pouca gente: " + day1);
        for (int d = 2; d <= 30; d++) w.gossipIn(a, d * DAY);
        long later = inA.stream().filter(p -> w.rumors().knows(p.id(), r.id())).count();
        assertTrue(later > day1, "com o tempo a notícia se espalha");
        int maxHops = inA.stream().map(p -> w.rumors().knowledge(p.id(), r.id())).flatMap(Optional::stream)
                .mapToInt(k -> k.hops()).max().orElse(0);
        assertTrue(maxHops >= 2, "passou de boca em boca");
        inA.stream().map(p -> w.rumors().knowledge(p.id(), r.id())).flatMap(Optional::stream)
                .forEach(k -> assertEquals(Math.pow(w.config().retellRetention(), k.hops()), k.fidelity(), 1e-4));
    }

    @Test
    void helpingOneGoblinDoesNotBefriendAllGoblins() {
        WorldSim w = world(7);
        Settlement home = settlement(w, "Toca", MOSSFANG_CLAN, 0, 0);
        Settlement far = settlement(w, "Longe", MOSSFANG_CLAN, 3000, 0);
        Settlement rival = settlement(w, "Forja", IRONBELLY_CLAN, 0, 500);
        List<Persona> homeFolk = populate(w, home, 8);
        populate(w, far, 8);
        populate(w, rival, 8);
        Persona saved = homeFolk.get(0);
        Rumor rescue = new Rumor(UUID.randomUUID(), Deed.SAVED_MY_LIFE, PLAYER, saved.asSubject(), saved.faction(),
                saved.home(), 0, Optional.of(home.center()), 1f);
        w.witness(rescue, List.of(saved), 0);
        for (int d = 1; d <= 20; d++) w.gossipIn(home, d * DAY);
        long t = 20 * DAY;
        Opinion individual = w.reputation().individual(saved.id(), PLAYER, t);
        Opinion community = w.reputation().community(home.id(), PLAYER, t);
        assertTrue(individual.gratitude() > community.gratitude(), "quem foi salvo é mais grato que a comunidade");
        assertTrue(community.gratitude() > 0, "a comunidade dele passou a ver o jogador com bons olhos");
        assertTrue(w.reputation().community(far.id(), PLAYER, t).isUnknown(), "uma vila distante do mesmo clã não sabe");
        assertTrue(w.reputation().community(rival.id(), PLAYER, t).isUnknown(), "o clã rival não sabe");
    }

    @Test
    void scheduledGossipRunsSeveralRoundsButRespectsDailyLimit() {
        WorldSim w = world(13);
        Settlement a = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        List<Persona> inA = populate(w, a, 40);
        w.witness(attack(w, inA.get(0), a, 0), inA.subList(0, 1), 0);
        for (long t = 0; t < 400; t += 20) w.scheduler().tick(t, 50_000_000);
        long early = inA.stream().filter(p -> !w.rumors().knownBy(p.id()).isEmpty()).count();
        for (long t = 400; t < DAY; t += 20) w.scheduler().tick(t, 50_000_000);
        long knowers = inA.stream().filter(p -> !w.rumors().knownBy(p.id()).isEmpty()).count();
        // Várias rodadas no mesmo dia: quem ouviu também reconta.
        assertTrue(knowers > early, "a notícia continuou se espalhando ao longo do dia: " + early + " -> " + knowers);
        assertTrue(early < 40, "nos primeiros 20 segundos ainda não chegou a todos: " + early);
    }

    @Test
    void nobodyTalksMoreThanTheDailyLimit() {
        // Sem o limite, 120 rodadas por dia x 40 pessoas dariam milhares de conversas.
        WorldSim w = world(13);
        Settlement a = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        List<Persona> inA = populate(w, a, 40);
        w.witness(attack(w, inA.get(0), a, 0), inA.subList(0, 1), 0);
        int told = 0;
        for (long t = 0; t < DAY; t += 200) told += w.gossipIn(a, t);
        assertTrue(told <= 40 * SimConfig.DEFAULT.maxTalksPerDay(), "conversas no dia: " + told);
    }

    @Test
    void layersAggregateAndLeaderWeighsMore() {
        WorldSim w = world(8);
        Settlement s = settlement(w, "Toca", MOSSFANG_CLAN, 0, 0);
        List<Persona> folk = populate(w, s, 4);
        s.setLeader(Optional.of(folk.get(0).id()));
        Group family = new Group(UUID.randomUUID(), Group.Kind.FAMILY, List.of(), Optional.empty());
        w.communities().addGroup(family);
        w.join(family, folk.get(0));
        w.join(family, folk.get(1));
        Rumor insult = new Rumor(UUID.randomUUID(), Deed.ATTACKED_ME, PLAYER, folk.get(0).asSubject(), folk.get(0).faction(),
                folk.get(0).home(), 0, Optional.empty(), 1f);
        w.witness(insult, List.of(folk.get(0)), 0);

        Opinion leaderOnly = w.reputation().community(s.id(), PLAYER, 10);
        // média com pesos: líder 3, outros 1 → 3/6 da opinião do líder
        Opinion leader = w.reputation().individual(folk.get(0).id(), PLAYER, 10);
        assertEquals(leader.resentment() * 3 / 6, leaderOnly.resentment(), 1e-5);
        assertTrue(w.reputation().group(family.id(), PLAYER, 10).resentment() > 0);

        var faction = w.reputation().faction(MOSSFANG_CLAN, PLAYER, 10);
        assertEquals(leaderOnly.resentment(), faction.opinion().resentment(), 1e-5);
        assertTrue(faction.decree().isEmpty());
        w.decree(new Decree(MOSSFANG_CLAN, PLAYER, Decree.Type.WANTED, 11));
        var civ = w.reputation().civilization(GOBLINOID, PLAYER, 12);
        assertEquals(Decree.Type.WANTED, civ.strictestDecree().orElseThrow().type());
    }

    @Test
    void reputationCacheIsReusedAndInvalidatedByNewMemories() {
        WorldSim w = world(9);
        Settlement s = settlement(w, "Toca", MOSSFANG_CLAN, 0, 0);
        List<Persona> folk = populate(w, s, 5);
        w.reputation().community(s.id(), PLAYER, 1);
        long misses = w.reputation().cacheMisses();
        w.reputation().community(s.id(), PLAYER, 2);
        assertEquals(misses, w.reputation().cacheMisses(), "segunda consulta no mesmo dia vem do cache");
        w.witness(new Rumor(UUID.randomUUID(), Deed.GAVE_GIFT, PLAYER, folk.get(0).asSubject(), folk.get(0).faction(),
                folk.get(0).home(), 3, Optional.empty(), 1f), List.of(folk.get(0)), 3);
        assertTrue(w.reputation().community(s.id(), PLAYER, 3).gratitude() > 0, "nova lembrança invalida o cache");
    }

    @Test
    void diplomacyIsSymmetricWithStrangerDefaults() {
        WorldSim w = world(10);
        assertEquals(DiplomaticStatus.HOSTILE, w.diplomacy().get(GOBLINOID, ILLAGER_EMPIRE, w.definitions()).status(),
                "o mais desconfiado define a postura inicial");
        w.diplomacy().set(ILLAGER_EMPIRE, GOBLINOID, DiplomaticStatus.TRUCE, 10, 500);
        assertEquals(DiplomaticStatus.TRUCE, w.diplomacy().get(GOBLINOID, ILLAGER_EMPIRE, w.definitions()).status());
    }

    @Test
    void wholeWorldRoundTripsThroughVersionedCodec() {
        WorldSim w = world(11);
        Settlement a = settlement(w, "Brejo", MOSSFANG_CLAN, 0, 0);
        Settlement b = settlement(w, "Colina", MOSSFANG_CLAN, 800, 0);
        List<Persona> inA = populate(w, a, 5);
        populate(w, b, 3);
        Group crew = new Group(UUID.randomUUID(), Group.Kind.CREW, List.of(inA.get(0).id(), inA.get(1).id()), Optional.of(inA.get(0).id()));
        w.communities().addGroup(crew);
        w.witness(attack(w, inA.get(0), a, 10), inA.subList(0, 3), 10);
        w.dispatchCourier(Courier.Kind.CARAVAN, a, b, 20, 0.5, Optional.of(inA.get(4)));
        w.decree(new Decree(MOSSFANG_CLAN, PLAYER, Decree.Type.BANNED, 30));
        w.diplomacy().set(GOBLINOID, VILLAGER_LEAGUE, DiplomaticStatus.ALLIED, 40, 40);
        w.killPersona(inA.get(3), 50);

        JsonElement saved = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        JsonElement again = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, back).getOrThrow();
        assertEquals(saved, again, "salvar → carregar → salvar dá o mesmo resultado");

        WorldSim reloaded = new WorldSim(definitions(), SimConfig.DEFAULT, back, new BudgetScheduler());
        assertEquals(w.personas().size(), reloaded.personas().size());
        assertEquals(w.personas().inChunk(a.center().dimension(), 0, 0).size(),
                reloaded.personas().inChunk(a.center().dimension(), 0, 0).size(), "índice espacial reconstruído");
        assertEquals(w.reputation().community(a.id(), PLAYER, 60), reloaded.reputation().community(a.id(), PLAYER, 60));
        assertEquals(1, reloaded.rumors().couriers().size());
    }

    @Test
    void personaLimitIsEnforced() {
        WorldSim w = world(12, new SimConfig(3, 32, 16, 0.8f, 0.15f, 4, 8, 4));
        for (int i = 0; i < 3; i++) assertTrue(w.createPersona("g" + i, GOBLIN, Optional.empty(), at(0, 0), 0).isPresent());
        assertTrue(w.createPersona("extra", GOBLIN, Optional.empty(), at(0, 0), 0).isEmpty());
    }
}
