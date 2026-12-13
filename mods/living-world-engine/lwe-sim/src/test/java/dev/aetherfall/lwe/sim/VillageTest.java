package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.Schedule;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.SimConfig;
import dev.aetherfall.lwe.sim.world.SimEvents;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import dev.aetherfall.lwe.sim.world.VillageService;
import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Evolução da vila: níveis, guardas, moradores novos e a reserva de suprimentos. */
class VillageTest {
    static final Key GATHERER = Key.lwe("gatherer"), GUARD = Key.lwe("guard"), FARMER = Key.lwe("farmer"),
            SMITH = Key.lwe("smith");
    static final Key BREAD = new Key("minecraft", "bread"), ARROW = new Key("minecraft", "arrow");

    static BuildingPlan plan(String id, BuildingFunction f, int beds) {
        return new BuildingPlan(new BuildingDef(Key.lwe(id), f, new Key("minecraft", "village/" + id), List.of(), 0),
                7, 5, 7, 100, Map.of(new Key("minecraft", "oak_planks"), 10), Set.of(), beds, 0, Set.of());
    }

    static final BuildingPlan HOUSE = plan("house", BuildingFunction.HOUSING, 3), FARM = plan("farm", BuildingFunction.FARM, 0),
            WORKSHOP = plan("workshop", BuildingFunction.WORKSHOP, 0);

    static WorldSim world(long seed) {
        Definitions defs = Definitions.builder()
                .species(new SpeciesDef(VILLAGER, true, 600, Map.of(), List.of(FARMER, GATHERER, GUARD, SMITH), Optional.empty(), 9, 0.8f))
                .faction(new FactionDef(MERCHANT_GUILD, "Guilda", Optional.empty(), List.of(VILLAGER), List.of(), FactionValues.DEFAULT))
                .profession(new ProfessionDef(FARMER, WorkKind.FARM, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(GATHERER, WorkKind.GATHER, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(SMITH, WorkKind.CRAFT, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(GUARD, WorkKind.PATROL, Schedule.DEFAULT, true))
                .build();
        WorldSim w = new WorldSim(defs, SimConfig.DEFAULT, WorldData.fresh(seed), new BudgetScheduler());
        w.setCatalog(dev.aetherfall.lwe.sim.life.ItemCatalog.of(Map.of(BREAD, 5)));
        w.setBlueprints(new dev.aetherfall.lwe.sim.build.Blueprints(List.of(HOUSE, FARM, WORKSHOP), List.of()));
        return w;
    }

    static void built(Settlement s, BuildingPlan p, int n) {
        for (int i = 0; i < n; i++) {
            Building b = new Building(UUID.randomUUID(), p.def().id(), 20 + 10 * s.buildings().size(), 64, 0, 0, 7, 7, 10, 0,
                    Map.of(), Map.of(), Building.Stage.PLANNED, 0);
            b.adminComplete();
            s.buildings().add(b);
        }
    }

    static Settlement village(WorldSim w, int gatherers, int guards) {
        Settlement s = settlement(w, "Vila", MERCHANT_GUILD, 0, 0);
        for (int i = 0; i < gatherers; i++) w.assignProfession(resident(w, s, "c" + i, VILLAGER), GATHERER);
        for (int i = 0; i < guards; i++) w.assignProfession(resident(w, s, "g" + i, VILLAGER), GUARD);
        w.stockIn(s, BREAD, 200, StockReason.ADMIN, 0);
        return s;
    }

    @Test
    void aCampBecomesAHamletWhenEverythingIsThere() {
        WorldSim w = world(1);
        Settlement s = village(w, 5, 1);
        assertEquals(SettlementTier.CAMP, s.tier());
        var check = w.villages().check(s, SettlementTier.HAMLET);
        assertFalse(check.ok());
        assertTrue(check.missing().stream().anyMatch(m -> m.contains("casas")), check.missing().toString());
        assertTrue(check.missing().stream().anyMatch(m -> m.contains("farm")), check.missing().toString());
        built(s, HOUSE, 2);
        built(s, FARM, 1);
        assertTrue(w.villages().check(s, SettlementTier.HAMLET).ok(), w.villages().check(s, SettlementTier.HAMLET).missing().toString());
        int radius = s.radius();
        List<SettlementTier> seen = new ArrayList<>();
        w.bus().subscribe(SimEvents.SettlementTierChanged.class, e -> seen.add(e.to()));
        assertTrue(w.villages().evolve(s, 0));
        assertEquals(SettlementTier.HAMLET, s.tier());
        assertEquals(List.of(SettlementTier.HAMLET), seen);
        assertTrue(s.radius() >= Math.max(radius, SettlementTier.HAMLET.radius()));
        assertFalse(w.villages().evolve(s, 0), "um degrau por vez: a vila ainda não tem oficina");
    }

    @Test
    void withoutFoodTheVillageDoesNotGrow() {
        WorldSim w = world(2);
        Settlement s = settlement(w, "Vila faminta", MERCHANT_GUILD, 0, 0);
        for (int i = 0; i < 6; i++) w.assignProfession(resident(w, s, "c" + i, VILLAGER), i == 0 ? GUARD : GATHERER);
        built(s, HOUSE, 2);
        built(s, FARM, 1);
        assertFalse(w.villages().evolve(s, 0));
        assertTrue(w.villages().check(s, SettlementTier.HAMLET).missing().stream().anyMatch(m -> m.contains("comida")));
    }

    @Test
    void losingMostPeopleDropsALevel() {
        WorldSim w = world(3);
        Settlement s = village(w, 11, 2);
        s.setTier(SettlementTier.VILLAGE);
        List<Persona> people = s.residentList().stream().map(id -> w.personas().get(id).orElseThrow()).toList();
        for (Persona p : people.subList(0, 7)) w.killPersona(p, 0);   // sobram 6 de 13 (< 60% de 12)
        assertTrue(w.villages().evolve(s, 0));
        assertEquals(SettlementTier.HAMLET, s.tier());
        assertTrue(s.radius() >= SettlementTier.VILLAGE.radius(), "o raio não encolhe");
    }

    @Test
    void aVillagePromotesOneGuardInThreeToChampion() {
        Key champion = Key.lwe("champion");
        Definitions defs = Definitions.builder()
                .species(new SpeciesDef(VILLAGER, true, 600, Map.of(), List.of(GATHERER, GUARD, champion), Optional.empty(), 9, 0.8f))
                .faction(new FactionDef(MERCHANT_GUILD, "Guilda", Optional.empty(), List.of(VILLAGER), List.of(), FactionValues.DEFAULT))
                .profession(new ProfessionDef(GATHERER, WorkKind.GATHER, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(GUARD, WorkKind.PATROL, Schedule.DEFAULT, true))
                .profession(new ProfessionDef(champion, WorkKind.PATROL, Schedule.DEFAULT, true, 2.5f, Optional.of(Key.lwe("villager_champion"))))
                .build();
        WorldSim w = new WorldSim(defs, SimConfig.DEFAULT, WorldData.fresh(9), new BudgetScheduler());
        Settlement s = village(w, 12, 6);
        assertEquals(0, w.villages().keepChampions(s), "aldeia pequena não tem campeão");
        s.setTier(SettlementTier.VILLAGE);
        assertEquals(2, w.villages().keepChampions(s));
        assertEquals(0, w.villages().keepChampions(s));
        // Campeões continuam contando como guardas (armados): a vila não troca mais ninguém de profissão por isso.
        assertEquals(0, w.villages().keepGuards(s));
        // Na guerra, o Campeão vale 2,5 guardas.
        Persona champ = s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.profession().equals(Optional.of(champion))).findFirst().orElseThrow();
        Persona guard = s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.profession().equals(Optional.of(GUARD))).findFirst().orElseThrow();
        assertEquals(2.5f * w.war().fighter(guard).power(), w.war().fighter(champ).power(), 1e-4);
    }

    @Test
    void theTierKeepsItsGuards() {
        WorldSim w = world(4);
        Settlement s = village(w, 12, 0);
        s.setTier(SettlementTier.VILLAGE);
        assertEquals(2, w.villages().keepGuards(s));
        assertEquals(0, w.villages().keepGuards(s));
        long guards = s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.profession().equals(Optional.of(GUARD))).count();
        assertEquals(2, guards);
    }

    @Test
    void aTinyCampDoesNotTurnEveryoneIntoGuards() {
        WorldSim w = world(5);
        Settlement s = village(w, 2, 0);
        s.setTier(SettlementTier.TOWN);   // pede 4 guardas, mas só tem 2 moradores
        assertEquals(1, w.villages().keepGuards(s));
    }

    @Test
    void newcomersArriveOnlyWithSpareBedsAndFood() {
        WorldSim w = world(6);
        Settlement s = village(w, 3, 1);
        SplittableRandom r = new SplittableRandom(1);
        assertTrue(w.villages().arrive(s, 0, r).isEmpty(), "sem casa pronta, ninguém vem");
        assertTrue(w.villages().arrivalBlockers(s).get(0).contains("cama"));
        built(s, HOUSE, 2);   // 6 camas para 4 moradores
        Persona p = w.villages().arrive(s, 0, r).orElseThrow();
        assertTrue(s.residents().contains(p.id()));
        assertEquals(Optional.of(MERCHANT_GUILD), p.faction());
        assertEquals(VILLAGER, p.species());
        assertTrue(p.inventory().count(BREAD) > 0, "chegou e pegou comida do estoque");
        assertEquals(List.of(), s.ledger().reconcile(s.stockpile()), "a comida saiu pelo livro-caixa");
        w.villages().arrive(s, 0, r).orElseThrow();
        assertTrue(w.villages().arrive(s, 0, r).isEmpty(), "6 moradores em 6 camas: cheio");
    }

    @Test
    void aNewGuardTakesArrowsFromTheReserve() {
        WorldSim w = world(7);
        Settlement s = village(w, 6, 0);
        s.setTier(SettlementTier.HAMLET);    // pede 1 guarda, não tem nenhum
        built(s, HOUSE, 3);
        w.stockIn(s, ARROW, 40, StockReason.ADMIN, 0);
        Persona p = w.villages().arrive(s, 0, new SplittableRandom(3)).orElseThrow();
        assertEquals(Optional.of(GUARD), p.profession());
        assertEquals(16, p.inventory().count(ARROW));
        assertEquals(24, s.stockpile().count(ARROW));
    }

    @Test
    void theReserveOfTheTierBecomesDemand() {
        WorldSim w = world(8);
        Settlement s = village(w, 6, 1);
        assertTrue(w.demandOf(s).isEmpty(), "acampamento não guarda reserva");
        s.setTier(SettlementTier.HAMLET);
        w.stockIn(s, ARROW, 10, StockReason.ADMIN, 0);
        assertEquals(6, w.demandOf(s).get(ARROW));
        assertEquals(32, w.demandOf(s).get(new Key("minecraft", "cobblestone")));
    }

    @Test
    void theNextTierAsksForItsBuildingsFirst() {
        WorldSim w = world(9);
        Settlement s = village(w, 6, 1);
        built(s, HOUSE, 3);
        var need = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, w.blueprints(), 7, VILLAGER);
        assertEquals(BuildingFunction.FARM, need.orElseThrow().function(), "a aldeia pede lavoura");
        built(s, FARM, 1);
        s.setTier(SettlementTier.HAMLET);
        need = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, w.blueprints(), 7, VILLAGER);
        assertEquals(BuildingFunction.WORKSHOP, need.orElseThrow().function(), "a vila pede oficina");
    }

    @Test
    void bedsForNewcomersComeBeforeTheNextTiersBuildings() {
        // Vilarejo de teste 5: Aldeia com 8 camas para 8 moradores ficou esperando ferro para o armeiro
        // e ninguém novo chegava. Se o próximo nível pede mais gente, primeiro as camas.
        WorldSim w = world(11);
        Settlement s = village(w, 6, 1);
        built(s, HOUSE, 2);
        built(s, FARM, 1);
        s.setTier(SettlementTier.HAMLET);
        var need = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, w.blueprints(), 6, VILLAGER);
        assertEquals(BuildingFunction.HOUSING, need.orElseThrow().function(), "6 camas para 6 moradores: casa antes da oficina");
        built(s, HOUSE, 1);
        need = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, w.blueprints(), 6, VILLAGER);
        assertEquals(BuildingFunction.WORKSHOP, need.orElseThrow().function(), "com camas sobrando, a oficina");
    }

    @Test
    void moreEmptyBedsBringNewcomersFaster() {
        // Vilarejo de teste 8: com 2 camas vazias só chegaram 2 moradores em 10 dias.
        WorldSim w = world(11);
        Settlement s = village(w, 6, 1);
        built(s, HOUSE, 2);
        assertEquals(0f, w.villages().arrivalChance(s), 1e-6, "sem cama vazia ninguém vem");
        built(s, HOUSE, 1);
        int free = w.villages().beds(s) - 6;
        assertTrue(free >= 2, "a casa nova trouxe camas vazias: " + free);
        assertTrue(w.villages().arrivalChance(s) > VillageService.ARRIVAL_CHANCE, "com várias camas vazias vem gente mais depressa");
        assertTrue(w.villages().arrivalChance(s) <= 0.9f);
    }

    @Test
    void aBuildingNobodyCanBuildDoesNotBlockTheVillage() {
        // Vilarejo de teste 9: a Vila parou de construir pedindo uma torre de vigia que nenhuma planta de Villager tem
        // (as torres deles vêm de mods do pack).
        WorldSim w = world(11);
        Settlement s = village(w, 15, 2);
        built(s, HOUSE, 7);
        built(s, FARM, 1);
        built(s, WORKSHOP, 1);
        s.setTier(SettlementTier.VILLAGE);
        var missing = w.villages().check(s, SettlementTier.TOWN).missing();
        assertFalse(missing.contains("watchtower"), "sem planta de torre, a Cidade não cobra torre: " + missing);
        var need = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, w.blueprints(), 17, VILLAGER);
        assertTrue(need.isEmpty() || need.get().function() != BuildingFunction.WATCHTOWER, "não pede torre que não sabe fazer: " + need);
    }

    @Test
    void aWellOnlyOtherSpeciesBuildDoesNotStopTheQueue() {
        // Goblins e Pillagers: o planejador pedia um poço (só os Villagers têm planta de poço) e nunca mais fazia casa.
        WorldSim w = world(12);
        BuildingPlan well = new BuildingPlan(new BuildingDef(Key.lwe("well"), BuildingFunction.WELL, new Key("minecraft", "village/well"),
                List.of(VILLAGER), 0), 3, 3, 3, 10, Map.of(), Set.of(), 0, 10, Set.of());
        w.setBlueprints(new dev.aetherfall.lwe.sim.build.Blueprints(List.of(HOUSE, FARM, WORKSHOP, well), List.of()));
        Settlement s = village(w, 7, 0);
        built(s, HOUSE, 3);
        built(s, FARM, 1);
        built(s, WORKSHOP, 1);
        Key goblin = Key.lwe("goblin");
        var need = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, w.blueprints(), 7, goblin);
        assertTrue(need.isEmpty() || need.get().function() != BuildingFunction.WELL, "não pede poço que o Goblin não sabe fazer: " + need);
        var villagers = dev.aetherfall.lwe.sim.build.SettlementPlanner.need(s, w.blueprints(), 7, VILLAGER);
        assertEquals(BuildingFunction.WELL, villagers.map(n -> n.function()).orElse(null), "o Villager faz o poço: " + villagers);
    }

    @Test
    void tierSurvivesSaveAndLoad() {
        WorldSim w = world(10);
        Settlement s = village(w, 3, 1);
        s.setTier(SettlementTier.TOWN);
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        Settlement s2 = new WorldSim(w.definitions(), SimConfig.DEFAULT, back, new BudgetScheduler())
                .communities().settlement(s.id()).orElseThrow();
        assertEquals(SettlementTier.TOWN, s2.tier());
        assertEquals(s.radius(), s2.radius());
    }

    @Test
    void aVillageGrowsByItselfOverTime() {
        WorldSim w = world(11);
        Settlement s = village(w, 5, 1);
        built(s, HOUSE, 4);
        built(s, FARM, 1);
        w.stockIn(s, BREAD, 600, StockReason.ADMIN, 0);
        int before = s.residents().size();
        for (long t = 1000; t <= 20 * 24000L; t += 1000) w.economyHour(s, t);
        assertTrue(s.residents().size() > before, "chegou gente em 20 dias: " + before + " → " + s.residents().size());
        assertTrue(s.residents().size() <= 12, "no máximo as camas: " + s.residents().size());
        assertEquals(SettlementTier.HAMLET, s.tier(), "virou aldeia");
    }

    @Test
    void aCampThatLostItsGuardStillGetsOneWhenThatIsAllItLacks() {
        // Acampamento não pede guarda, Aldeia pede 1: com tudo o mais pronto, um coletor vira guarda.
        WorldSim w = world(8);
        Settlement s = village(w, 6, 0);
        built(s, HOUSE, 2);
        built(s, FARM, 1);
        assertEquals(SettlementTier.CAMP, s.tier());
        assertEquals(List.of("0/1 guardas"), w.villages().check(s, SettlementTier.HAMLET).missing());
        assertEquals(1, w.villages().keepGuards(s));
        assertTrue(w.villages().evolve(s, 0));
        assertEquals(SettlementTier.HAMLET, s.tier());
    }
}
