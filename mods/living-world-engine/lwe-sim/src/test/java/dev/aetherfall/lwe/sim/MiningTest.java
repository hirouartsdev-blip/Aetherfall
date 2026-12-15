package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.sim.economy.MineSite;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.economy.Survey;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.Schedule;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.work.Expedition;
import dev.aetherfall.lwe.sim.work.MiningConfig;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Mineração em grupo: quem vai, aonde, de noite também, monstros na mina, volta e entrega. */
class MiningTest {
    static final Key GATHERER = Key.lwe("gatherer"), PORTER = Key.lwe("porter");
    static final Key COBBLE = new Key("minecraft", "cobblestone"), COAL = new Key("minecraft", "coal"),
            IRON = new Key("minecraft", "raw_iron");
    static final Key STONE_G = Key.lwe("stone"), COAL_G = Key.lwe("coal"), IRON_G = Key.lwe("iron");

    static WorldSim world(long seed) {
        Definitions defs = WarTest.defsBuilder()
                .species(new dev.aetherfall.lwe.sim.civ.SpeciesDef(VILLAGER, true, 600, Map.of(),
                        List.of(WarTest.GUARD, WarTest.FARMER, GATHERER, PORTER), Optional.empty(), 9, 0.8f))
                .profession(new ProfessionDef(GATHERER, WorkKind.GATHER, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(PORTER, WorkKind.HAUL, Schedule.DEFAULT, false))
                .build();
        WorldSim w = new WorldSim(defs, dev.aetherfall.lwe.sim.world.SimConfig.DEFAULT, WorldData.fresh(seed),
                new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        w.setCatalog(dev.aetherfall.lwe.sim.life.ItemCatalog.of(Map.of(WarTest.BREAD, 5)));
        w.setGatherables(List.of(
                new GatherDef(STONE_G, COBBLE, 10, 1, true, false, List.of(), 64, 0, 0, true),
                new GatherDef(COAL_G, COAL, 1.5f, 1, true, false, List.of("#minecraft:coal_ores"), 16, 0, 0, true),
                new GatherDef(IRON_G, IRON, 0.5f, 1, true, false, List.of("#minecraft:iron_ores"), 8, 0, 0, true)));
        return w;
    }

    record Fixture(WorldSim w, Settlement home, List<Persona> gatherers, List<Persona> guards) {}

    static Fixture village(long seed, int gatherers, int guards, MineSite... mines) {
        WorldSim w = world(seed);
        Settlement s = settlement(w, "Vila Mineira", MERCHANT_GUILD, 0, 0);
        w.stockIn(s, WarTest.BREAD, 40, StockReason.ADMIN, 0);
        s.setSurvey(new Survey(0, Map.of(), Map.of(), 25, Map.of(), List.of(mines)));
        List<Persona> g = new ArrayList<>();
        for (int i = 0; i < gatherers; i++) {
            Persona p = resident(w, s, "Coletor " + i, VILLAGER);
            w.assignProfession(p, i < 2 ? GATHERER : PORTER);
            g.add(p);
        }
        List<Persona> guards0 = WarTest.people(w, s, VILLAGER, WarTest.GUARD, guards);
        return new Fixture(w, s, g, guards0);
    }

    static MineSite site(double x, int faces, Map<Key, Integer> ores) {
        return new MineSite(new Location(Location.OVERWORLD, x, 64, 0), faces, ores);
    }

    /** Avança uma hora de cada vez até o grupo acabar (ou o limite). */
    static long runUntilDone(WorldSim w, Expedition e, long from) {
        long t = from;
        for (int h = 0; h < 72 && w.mining().book().get(e.id()).isPresent(); h++) {
            t += 1000;
            w.mining().advance(t);
        }
        return t;
    }

    /**
     * Rodada de 7 dias no pack: o grupo com corpo não achava caminho até a mina (penhasco) e ficou a semana inteira na
     * saída, segurando o construtor e o coletor. Agora, passado o triplo do tempo de caminhada, desiste daquela mina,
     * volta e a vila escolhe outra.
     */
    @Test
    void aGroupThatCannotReachTheMineGivesUpAndPicksAnother() {
        Fixture f = village(9, 4, 0, site(60, 30, Map.of()), site(-80, 30, Map.of()));
        f.w().setEmbodied(id -> true); // todos com corpo, e os corpos não saem do lugar
        Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
        double first = e.site().x();
        long t = 0;
        for (int h = 0; h < 48 && e.phase() == Expedition.Phase.GO; h++) {
            t += 1000;
            f.w().mining().advance(t);
        }
        assertEquals(Expedition.Phase.RETURN, e.phase(), "desistiu de uma mina que não alcança");
        t = runUntilDone(f.w(), e, t);
        assertTrue(f.w().mining().book().get(e.id()).isEmpty(), "o grupo se desfez");
        assertFalse(f.w().isAway(e.workers().get(0)), "o trabalhador voltou à vila");
        Expedition next = f.w().mining().plan(f.home(), t).orElseThrow();
        assertNotEquals(first, next.site().x(), 0.01, "a próxima vai para outra mina");
    }

    @Test
    void sendsTwoOrThreeWorkersAndAnEscort() {
        Fixture f = village(1, 4, 2, site(60, 30, Map.of()));
        Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
        assertTrue(e.workers().size() >= 2 && e.workers().size() <= 3, "trabalhadores: " + e.workers().size());
        assertEquals(1, e.escorts().size(), "com 2 guardas em casa, 1 vai de escolta");
        assertTrue(f.guards().stream().anyMatch(g -> e.escorts().contains(g.id())));
        assertEquals(60, e.site().x(), 0.01);
        assertTrue(f.w().isAway(e.workers().get(0)));
        assertTrue(f.w().mining().plan(f.home(), 0).isEmpty(), "um grupo por vez");
    }

    @Test
    void noEscortWhenOnlyOneGuardStaysHome() {
        Fixture f = village(2, 3, 1, site(60, 30, Map.of()));
        Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
        assertTrue(e.escorts().isEmpty(), "o único guarda fica protegendo a vila");
    }

    @Test
    void needsAtLeastTwoWorkers() {
        Fixture f = village(3, 1, 2, site(60, 30, Map.of()));
        assertTrue(f.w().mining().plan(f.home(), 0).isEmpty());
    }

    @Test
    void doesNotGoWhenNothingIsMissing() {
        Fixture f = village(4, 3, 0, site(60, 30, Map.of()));
        f.w().stockIn(f.home(), COBBLE, 64, StockReason.ADMIN, 0);
        f.w().stockIn(f.home(), COAL, 16, StockReason.ADMIN, 0);
        f.w().stockIn(f.home(), IRON, 8, StockReason.ADMIN, 0);
        assertTrue(f.w().mining().plan(f.home(), 0).isEmpty());
    }

    @Test
    void picksTheSiteWithOreOverAPlainOneAtSimilarDistance() {
        Fixture f = village(5, 3, 0, site(50, 20, Map.of()), site(-55, 20, Map.of(IRON_G, 6)));
        assertEquals(-55, f.w().mining().bestSite(f.home()).orElseThrow().at().x(), 0.01);
    }

    @Test
    void quarriesNextToTheVillageWhenTheSurveyFoundNothing() {
        Fixture f = village(6, 3, 0);
        Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
        assertTrue(e.site().horizontalDistance(f.home().center()) <= f.home().radius() + 16);
    }

    @Test
    void worksThroughTheNightAndBringsStoneHome() {
        Fixture f = village(7, 3, 2, site(80, 40, Map.of(COAL_G, 8)));
        f.w().mining().setConfig(new MiningConfig(true, 3, 6f, 150, 160, 0f, 64));
        long dusk = 12_000;   // sai ao anoitecer
        Expedition e = f.w().mining().plan(f.home(), dusk).orElseThrow();
        long t = dusk, workStart = -1, back = -1;
        for (int h = 0; h < 72 && f.w().mining().book().get(e.id()).isPresent(); h++) {
            t += 1000;
            f.w().mining().advance(t);
            if (workStart < 0 && e.phase() == Expedition.Phase.WORK) workStart = t;
            if (back < 0 && e.phase() == Expedition.Phase.RETURN) back = t;
        }
        assertTrue(f.w().mining().book().get(e.id()).isEmpty(), "o grupo voltou");
        assertTrue(workStart > 0 && workStart < 18_000, "começou a cavar de noite");
        assertTrue(back - workStart >= 6000, "ficou as 6 horas, mesmo de noite: " + (back - workStart));
        int cobble = f.home().stockpile().count(COBBLE), coal = f.home().stockpile().count(COAL);
        assertTrue(cobble > 0, "trouxe pedra");
        assertTrue(coal > 0, "trouxe carvão de onde viu carvão");
        assertTrue(cobble + coal + f.home().stockpile().count(IRON) <= 3 * 64, "no máximo o que 3 carregam");
        for (Persona p : f.gatherers()) assertFalse(f.w().isAway(p.id()));
    }

    @Test
    void monstersInTheMineHurtLessWithAnEscort() {
        // Por emboscada: com escolta o grupo segura mais lutas e os trabalhadores se ferem menos.
        int[] ambush = new int[2], held = new int[2];
        float[] workerHurt = new float[2];
        for (int seed = 0; seed < 60; seed++) {
            for (int k = 0; k < 2; k++) {
                boolean escort = k == 0;
                Fixture f = village(100 + seed, 3, escort ? 2 : 0, site(30, 30, Map.of()));
                f.w().mining().setConfig(new MiningConfig(true, 3, 6f, 150, 160, 0.5f, 64));
                Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
                List<java.util.UUID> workers = e.workers();
                int kk = k;
                f.w().bus().subscribe(dev.aetherfall.lwe.sim.world.SimEvents.ExpeditionAmbushed.class, ev -> {
                    ambush[kk]++;
                    if (ev.held()) held[kk]++;
                });
                runUntilDone(f.w(), e, 0);
                for (java.util.UUID id : workers) {
                    Persona p = f.w().personas().get(id).orElseThrow();
                    workerHurt[k] += p.alive() ? 1f - p.health() : 1f;
                }
            }
        }
        float heldWith = held[0] / (float) ambush[0], heldWithout = held[1] / (float) ambush[1];
        float hurtWith = workerHurt[0] / ambush[0], hurtWithout = workerHurt[1] / ambush[1];
        assertTrue(heldWith > heldWithout, "com escolta seguram mais lutas: " + heldWith + " contra " + heldWithout);
        assertTrue(hurtWith < hurtWithout, "com escolta os trabalhadores se ferem menos por luta: " + hurtWith + " contra " + hurtWithout);
    }

    @Test
    void checkingMoreOftenDoesNotChangeDangerOrYield() {
        // O servidor confere a cada 200 ticks; o teste antigo a cada 1000. O resultado por hora tem de ser parecido.
        int[] ambush = new int[2], haul = new int[2];
        int[] step = {1000, 200};
        for (int seed = 0; seed < 40; seed++) {
            for (int k = 0; k < 2; k++) {
                Fixture f = village(300 + seed, 3, 2, site(30, 30, Map.of()));
                f.w().mining().setConfig(new MiningConfig(true, 3, 6f, 150, 160, 0.12f, 64));
                Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
                int kk = k;
                f.w().bus().subscribe(dev.aetherfall.lwe.sim.world.SimEvents.ExpeditionAmbushed.class, ev -> ambush[kk]++);
                long t = 0;
                while (f.w().mining().book().get(e.id()).isPresent() && t < 72_000) {
                    t += step[k];
                    f.w().mining().advance(t);
                }
                haul[k] += f.home().stockpile().count(COBBLE) + f.home().stockpile().count(COAL) + f.home().stockpile().count(IRON);
            }
        }
        assertTrue(ambush[1] < ambush[0] * 1.6 + 5, "emboscadas: a cada hora " + ambush[0] + ", a cada 200 ticks " + ambush[1]);
        assertTrue(haul[1] < haul[0] * 1.25 && haul[1] > haul[0] * 0.75, "carga: a cada hora " + haul[0] + ", a cada 200 ticks " + haul[1]);
    }

    @Test
    void ordinaryGatheringNoLongerProducesMinedThings() {
        Fixture f = village(8, 3, 0, site(60, 30, Map.of()));
        f.w().mining().setConfig(new MiningConfig(false, 3, 6f, 150, 160, 0f, 64));
        for (long t = 1000; t <= 48_000; t += 1000) f.w().economyHour(f.home(), t);
        assertEquals(0, f.home().stockpile().count(COBBLE), "pedra só vem da mina");
    }

    @Test
    void membersAwayDoNotWorkAtHome() {
        Fixture f = village(9, 3, 0, site(60, 30, Map.of()));
        Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
        for (java.util.UUID id : e.workers()) assertTrue(f.w().isAway(id));
    }

    @Test
    void expeditionSurvivesSaveAndLoad() {
        Fixture f = village(10, 3, 2, site(60, 30, Map.of(COAL_G, 3)));
        Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
        f.w().mining().advance(1000);
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, f.w().data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        WorldSim w2 = new WorldSim(f.w().definitions(), dev.aetherfall.lwe.sim.world.SimConfig.DEFAULT, back,
                new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        Expedition e2 = w2.mining().book().get(e.id()).orElseThrow();
        assertEquals(e.workers(), e2.workers());
        assertEquals(e.escorts(), e2.escorts());
        assertEquals(e.phase(), e2.phase());
        assertEquals(3, e2.ores().get(COAL_G));
        assertEquals(e.position().x(), e2.position().x(), 0.001);
    }

    @Test
    void groupWithEveryoneDeadEnds() {
        Fixture f = village(11, 3, 0, site(60, 30, Map.of()));
        Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
        for (java.util.UUID id : e.members()) f.w().killPersona(f.w().personas().get(id).orElseThrow(), 0);
        f.w().mining().advance(1000);
        assertTrue(f.w().mining().book().get(e.id()).isEmpty());
    }

    @Test
    void aSmallVillageWithOneGathererStillSendsMiners() {
        // Acampamento com 1 coletor, 1 lavrador e 1 guarda: antes ninguém ia minerar (precisava de 2 coletores).
        Fixture f = village(91, 1, 1, site(30, 12, Map.of(COAL_G, 4)));
        Persona farmer = resident(f.w(), f.home(), "Lavrador", VILLAGER);
        f.w().assignProfession(farmer, WarTest.FARMER);
        var e = f.w().mining().plan(f.home(), 0);
        assertTrue(e.isPresent(), "a vila pequena mandou um grupo minerar");
        assertEquals(2, e.get().workers().size(), "o coletor e o lavrador foram juntos");
        assertTrue(e.get().workers().stream().noneMatch(id -> f.guards().stream().anyMatch(g -> g.id().equals(id))),
                "o guarda fica na vila");
    }

    @Test
    void anUnescortedPartyRunsFromMonstersAndUsuallyComesHome() {
        // Sem guarda junto, quem cava corre da mina: perde metade da carga, sai ferido, mas quase sempre volta.
        int sent = 0, died = 0, ambushed = 0;
        for (int seed = 0; seed < 60; seed++) {
            Fixture f = village(300 + seed, 2, 0, site(30, 30, Map.of()));
            f.w().mining().setConfig(new MiningConfig(true, 3, 6f, 150, 160, 0.5f, 64));
            Expedition e = f.w().mining().plan(f.home(), 0).orElseThrow();
            int[] hits = new int[1];
            f.w().bus().subscribe(dev.aetherfall.lwe.sim.world.SimEvents.ExpeditionAmbushed.class, ev -> {
                hits[0]++;
                assertFalse(ev.held(), "sem escolta ninguém fica para lutar");
            });
            List<java.util.UUID> workers = e.workers();
            runUntilDone(f.w(), e, 0);
            ambushed += hits[0];
            for (java.util.UUID id : workers) {
                sent++;
                if (!f.w().personas().get(id).orElseThrow().alive()) died++;
            }
        }
        assertTrue(ambushed > 20, "o teste precisa de emboscadas: " + ambushed);
        assertTrue(died <= sent / 20, "morreram " + died + " de " + sent + " fugindo da mina");
    }

    @Test
    void aWoundedResidentHealsAtHomeWithFood() {
        Fixture f = village(7, 2, 0);
        Persona p = f.gatherers().get(0);
        p.setHealth(0.3f);
        for (long t = 0; t <= 48_000; t += 1000) f.w().live(p, t);
        assertTrue(p.health() > 0.9f, "depois de dois dias em casa com comida: " + p.health());
    }
}
