package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.civ.CivilizationDef;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.Schedule;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.war.Battle;
import dev.aetherfall.lwe.sim.war.WarConfig;
import dev.aetherfall.lwe.sim.war.Warband;
import dev.aetherfall.lwe.sim.world.SimConfig;
import dev.aetherfall.lwe.sim.world.SimEvents;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Guerra em terra: decisão de atacar, marcha, batalha em números, saque, volta e memória. */
class WarTest {
    static final Key SOLDIER = Key.lwe("soldier"), GUARD = Key.lwe("guard"), FARMER = Key.lwe("farmer");
    static final Key BREAD = new Key("minecraft", "bread"), IRON = new Key("minecraft", "iron_ingot");

    static Definitions defs() {
        return defsBuilder().build();
    }

    static Definitions.Builder defsBuilder() {
        return Definitions.builder()
                .species(new SpeciesDef(ILLAGER, true, 600, Map.of(), List.of(SOLDIER, FARMER), Optional.empty(), 9, 1.2f))
                .species(new SpeciesDef(VILLAGER, true, 600, Map.of(), List.of(GUARD, FARMER), Optional.empty(), 9, 0.8f))
                .species(new SpeciesDef(GOBLIN, true, 300, Map.of(), List.of(FARMER), Optional.empty(), 9, 0.7f))
                .species(new SpeciesDef(OGRE, true, 500, Map.of(), List.of(FARMER), Optional.empty(), 18, 3f))
                .profession(new ProfessionDef(SOLDIER, WorkKind.PATROL, Schedule.DEFAULT, true))
                .profession(new ProfessionDef(GUARD, WorkKind.PATROL, Schedule.DEFAULT, true))
                .profession(new ProfessionDef(FARMER, WorkKind.FARM, Schedule.DEFAULT, false))
                .civilization(new CivilizationDef(ILLAGER_EMPIRE, "Império Illager", DiplomaticStatus.HOSTILE))
                .civilization(new CivilizationDef(VILLAGER_LEAGUE, "Liga Villager", DiplomaticStatus.NEUTRAL))
                .civilization(new CivilizationDef(GOBLINOID, "Pacto Goblinoide", DiplomaticStatus.NEUTRAL))
                .faction(new FactionDef(PILLAGER_LEGION, "Legião Pillager", Optional.of(ILLAGER_EMPIRE), List.of(), List.of(),
                        new FactionValues(0.2f, 0.8f, 0.7f, 1f)))
                .faction(new FactionDef(MERCHANT_GUILD, "Guilda Mercante", Optional.of(VILLAGER_LEAGUE), List.of(), List.of(), FactionValues.DEFAULT))
                .faction(new FactionDef(MOSSFANG_CLAN, "Clã Presa-de-Musgo", Optional.of(GOBLINOID), List.of(), List.of(), FactionValues.DEFAULT));
    }

    static WorldSim world(long seed) {
        WorldSim w = new WorldSim(defs(), SimConfig.DEFAULT, WorldData.fresh(seed), new BudgetScheduler());
        w.setCatalog(ItemCatalog.of(Map.of(BREAD, 5)));
        return w;
    }

    static List<Persona> people(WorldSim w, Settlement s, Key species, Key job, int n) {
        List<Persona> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Persona p = resident(w, s, s.name() + " " + job.path() + " " + i, species);
            w.assignProfession(p, job);
            out.add(p);
        }
        return out;
    }

    static Fixture raid(long seed, int soldiers, int guards, double distance) {
        WorldSim w = world(seed);
        Settlement camp = settlement(w, "Acampamento Pillager", PILLAGER_LEGION, 0, 0);
        Settlement village = settlement(w, "Vila Villager", MERCHANT_GUILD, distance, 0);
        w.stockIn(camp, BREAD, 64, StockReason.ADMIN, 0);
        w.stockIn(village, BREAD, 40, StockReason.ADMIN, 0);
        w.stockIn(village, IRON, 20, StockReason.ADMIN, 0);
        people(w, camp, ILLAGER, SOLDIER, soldiers);
        people(w, village, VILLAGER, GUARD, guards);
        people(w, village, VILLAGER, FARMER, 4);
        // Desde a diplomacia (4.1) só há ataque com guerra declarada e motivo registrado.
        w.diplomacyService().declare(ILLAGER_EMPIRE, VILLAGER_LEAGUE, dev.aetherfall.lwe.sim.diplomacy.Motive.RAID, 0);
        return new Fixture(w, camp, village);
    }

    record Fixture(WorldSim w, Settlement camp, Settlement village) {}

    /** Primeiro dia em que o conselho resolve atacar (a vontade de atacar depende da sorte do dia). */
    static Warband councilUntilRaid(Fixture f) {
        for (int day = 0; day < 20; day++) {
            Optional<Warband> b = f.w().war().council(f.camp(), day * 24000L);
            if (b.isPresent()) return b.get();
        }
        return fail("O acampamento nunca atacou");
    }

    @Test
    void moreAndStrongerFightersWin() {
        List<Battle.Fighter> strong = new ArrayList<>(), weak = new ArrayList<>();
        for (int i = 0; i < 8; i++) strong.add(new Battle.Fighter(UUID.randomUUID(), 1.2f, 1.2f, 1f));
        for (int i = 0; i < 3; i++) weak.add(new Battle.Fighter(UUID.randomUUID(), 0.8f, 0.8f, 1f));
        int wins = 0;
        for (int seed = 0; seed < 50; seed++) {
            Battle.Result r = Battle.resolve(strong, weak, 0.45f, new Random(seed));
            if (r.winner() == Battle.Winner.ATTACKERS) wins++;
        }
        assertTrue(wins >= 45, "8 fortes contra 3 fracos venceram só " + wins + " de 50");
    }

    @Test
    void anOgreHoldsOffUnarmedGoblins() {
        Battle.Fighter ogre = new Battle.Fighter(UUID.randomUUID(), 3f, 3f, 1f);
        int ogreWins = 0;
        for (int seed = 0; seed < 50; seed++) {
            List<Battle.Fighter> goblins = new ArrayList<>();
            for (int i = 0; i < 3; i++) goblins.add(new Battle.Fighter(UUID.randomUUID(), 0.7f * 0.35f, 0.7f, 1f));
            if (Battle.resolve(goblins, List.of(ogre), 0.45f, new Random(seed)).winner() == Battle.Winner.DEFENDERS) ogreWins++;
        }
        assertTrue(ogreWins >= 45, "O Ogro só aguentou " + ogreWins + " de 50 vezes contra 3 Goblins desarmados");
    }

    @Test
    void councilSendsTheBestFightersAndKeepsAGarrison() {
        Fixture f = raid(1, 9, 1, 300);
        Warband b = councilUntilRaid(f);
        assertEquals(5, b.members().size(), "9 soldados: guarnição de 34% (arredondada para cima, 4) fica em casa");
        assertEquals(f.village().id(), b.target());
        assertEquals(DiplomaticStatus.WAR, f.w().diplomacy().get(ILLAGER_EMPIRE, VILLAGER_LEAGUE, f.w().definitions()).status());
        for (UUID m : b.members()) {
            Persona p = f.w().personas().get(m).orElseThrow();
            assertTrue(p.inventory().count(BREAD) > 0, "cada soldado leva ração");
        }
        assertTrue(f.w().war().council(f.camp(), 30 * 24000L).isEmpty(), "uma tropa por vez");
    }

    @Test
    void councilDoesNotAttackWhenItWouldLose() {
        Fixture f = raid(2, 4, 8, 300);
        for (int day = 0; day < 20; day++) assertTrue(f.w().war().council(f.camp(), day * 24000L).isEmpty());
    }

    @Test
    void councilDoesNotAttackBeyondScoutRange() {
        Fixture f = raid(3, 12, 1, WarConfig.DEFAULT.scoutRange() + 50);
        for (int day = 0; day < 20; day++) assertTrue(f.w().war().council(f.camp(), day * 24000L).isEmpty());
    }

    @Test
    void councilDoesNotAttackWithoutFoodAtHome() {
        Fixture f = raid(4, 12, 1, 300);
        f.w().stockOut(f.camp(), BREAD, 64, StockReason.ADMIN, 0);
        for (int day = 0; day < 20; day++) assertTrue(f.w().war().council(f.camp(), day * 24000L).isEmpty());
    }

    @Test
    void neutralNeighboursDoNotAttackEachOther() {
        WorldSim w = world(5);
        Settlement a = settlement(w, "Vila A", MERCHANT_GUILD, 0, 0);
        Settlement b = settlement(w, "Clã B", MOSSFANG_CLAN, 200, 0);
        w.stockIn(a, BREAD, 64, StockReason.ADMIN, 0);
        people(w, a, VILLAGER, GUARD, 12);
        people(w, b, GOBLIN, FARMER, 2);
        for (int day = 0; day < 20; day++) assertTrue(w.war().council(a, day * 24000L).isEmpty());
    }

    @Test
    void aRaidMarchesFightsPlundersAndComesHome() {
        Fixture f = raid(6, 9, 1, 300);
        List<Object> events = new ArrayList<>();
        f.w().bus().subscribe(SimEvents.BattleFought.class, events::add);
        f.w().bus().subscribe(SimEvents.RaidEnded.class, events::add);
        Warband b = councilUntilRaid(f);
        long t = b.since();
        int ironBefore = f.village().stockpile().count(IRON);
        // 300 blocos a 120 por hora: chega em 3 horas.
        f.w().war().advance(t + 1000);
        assertEquals(Warband.Phase.MARCH, b.phase());
        assertEquals(120, b.position().x(), 0.5);
        Persona soldier = f.w().personas().get(b.members().get(0)).orElseThrow();
        assertTrue(soldier.location().horizontalDistance(b.position()) <= 4.01, "os membros andam com a tropa");
        f.w().war().advance(t + 3000);
        assertEquals(Warband.Phase.RETURN, b.phase(), "chegou, lutou e está voltando");
        SimEvents.BattleFought fought = (SimEvents.BattleFought) events.get(0);
        assertTrue(fought.attackersWon(), "5 soldados Pillager contra 1 guarda e 4 fazendeiros");
        assertFalse(fought.physical());
        assertTrue(fought.defendersDead() > 0);
        assertTrue(f.village().stockpile().count(IRON) < ironBefore || f.village().stockpile().count(BREAD) < 40, "saque");
        int loot = b.loot().values().stream().mapToInt(Integer::intValue).sum();
        assertEquals(fought.loot(), loot);
        int breadAtCamp = f.camp().stockpile().count(BREAD);
        f.w().war().advance(t + 7000);
        assertTrue(f.w().war().book().band(b.id()).isEmpty(), "a tropa voltou e se desfez");
        assertTrue(f.camp().stockpile().count(BREAD) + f.camp().stockpile().count(IRON) >= breadAtCamp + loot - 1,
                "o saque entrou no estoque de casa");
        assertTrue(f.camp().ledger().toString() != null);
        assertTrue(f.w().war().council(f.camp(), t + 8000).isEmpty(), "descansa alguns dias depois de um ataque");
    }

    @Test
    void survivorsRememberTheAttackingFaction() {
        Fixture f = raid(7, 9, 1, 300);
        Warband b = councilUntilRaid(f);
        // Mais gente chega na vila depois que a tropa saiu: sempre sobra alguém que viu (a batalha tem sorte).
        people(f.w(), f.village(), VILLAGER, FARMER, 8);
        f.w().war().advance(b.since() + 3000);
        // Quem mais sofreu: entre os sobreviventes, o de maior ressentimento (viu o ataque e as mortes).
        Persona survivor = f.village().residentList().stream().map(id -> f.w().personas().get(id).orElseThrow())
                .filter(Persona::alive)
                .max(java.util.Comparator.comparingDouble(p -> p.mind().opinionOf(Subject.faction(PILLAGER_LEGION),
                        p.personality(), b.since() + 3000).resentment())).orElseThrow();
        var opinion = survivor.mind().opinionOf(Subject.faction(PILLAGER_LEGION), survivor.personality(), b.since() + 3000);
        assertTrue(opinion.resentment() > 0.2f, "ressentimento contra a Legião: " + opinion);
        assertTrue(opinion.fear() > 0f);
    }

    @Test
    void aLosingRaidRetreatsWithoutLoot() {
        Fixture f = raid(8, 6, 3, 300);
        Warband b = f.w().war().launch(f.camp(), f.village(), 0).orElseThrow();
        // Reforço inesperado chega na vila depois que a tropa saiu: a estimativa estava errada.
        people(f.w(), f.village(), OGRE, GUARD, 4);
        f.w().war().advance(3000);
        assertEquals(Warband.Phase.RETURN, b.phase());
        assertFalse(b.won());
        assertTrue(b.loot().isEmpty());
    }

    @Test
    void withBodiesInTheWorldTheFightIsRealAndTheSimOnlyWatches() {
        Fixture f = raid(9, 9, 1, 300);
        Warband b = f.w().war().launch(f.camp(), f.village(), 0).orElseThrow();
        Set<UUID> embodied = new HashSet<>(b.members());
        f.w().setEmbodied(embodied::contains);
        // Com corpos, a posição da tropa segue os corpos: a simulação não empurra ninguém.
        f.w().war().advance(1000);
        assertEquals(0, b.position().x(), 0.5);
        // Os corpos andaram até a vila (no jogo é a IA que anda).
        for (UUID m : b.members()) f.w().movePersona(f.w().personas().get(m).orElseThrow(), f.village().center());
        f.w().war().advance(2000);
        assertEquals(Warband.Phase.BATTLE, b.phase(), "luta de verdade: espera as entidades");
        // Os defensores morreram no mundo.
        for (UUID id : f.village().residentList()) f.w().personas().get(id).ifPresent(p -> f.w().killPersona(p, 2100));
        f.w().war().advance(2200);
        assertEquals(Warband.Phase.RETURN, b.phase());
        assertTrue(b.won());
    }

    @Test
    void bandsSurviveSaveAndLoad() {
        Fixture f = raid(10, 9, 1, 300);
        Warband b = f.w().war().launch(f.camp(), f.village(), 0).orElseThrow();
        f.w().war().advance(1000);
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, f.w().data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        WorldSim w2 = new WorldSim(defs(), SimConfig.DEFAULT, back, new BudgetScheduler());
        Warband b2 = w2.war().book().band(b.id()).orElseThrow();
        assertEquals(b.members(), b2.members());
        assertEquals(b.position().x(), b2.position().x(), 1e-6);
        assertEquals(Warband.Phase.MARCH, b2.phase());
        assertTrue(w2.war().bandOf(b.members().get(0)).isPresent());
    }
}
