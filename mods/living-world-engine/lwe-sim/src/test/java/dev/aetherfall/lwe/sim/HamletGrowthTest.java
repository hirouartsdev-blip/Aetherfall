package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.build.Blueprints;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.build.SettlementPlanner;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.ConstructionTest.*;
import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Item 1.3 de 19-o-que-falta: na rodada de 7 dias no pack, o Vau das Pedras (Villagers, 8 moradores na fundação) fez a
 * casa do pescador (1 cama, 323 blocos), a casa pequena (1 cama) e começou a casa média (530 blocos), mas nunca a
 * plantação, e por isso nunca virou Aldeia. Aqui, plantas com os mesmos tamanhos e camas.
 */
class HamletGrowthTest {
    static BuildingPlan plan(String id, BuildingFunction f, int priority, int beds, int planks, int cobble) {
        BuildingDef def = new BuildingDef(Key.lwe(id), f, mc("village/" + id), List.of(), priority);
        return new BuildingPlan(def, 7, 5, 7, planks + cobble, Map.of(PLANKS, planks, COBBLE, cobble), Set.of(TABLE), beds, 0, Set.of());
    }

    // Tamanhos das plantas do jogo (blocos): pescador 323, casa pequena 153, casa média 530, casa grande ~700, plantação 173.
    static final BuildingPlan FISHER = plan("fisher", BuildingFunction.HOUSING, 0, 1, 200, 123),
            SMALL = plan("small", BuildingFunction.HOUSING, 1, 1, 100, 53),
            MEDIUM = plan("medium", BuildingFunction.HOUSING, 2, 3, 330, 200),
            BIG = plan("big", BuildingFunction.HOUSING, 3, 4, 450, 250),
            FIELD = plan("field", BuildingFunction.FARM, 0, 0, 40, 133);

    static void done(Settlement s, BuildingPlan p) {
        Building b = new Building(UUID.randomUUID(), p.def().id(), 20 + 12 * s.buildings().size(), 64, 0, 0, 7, 7, 10, 0,
                Map.of(), Map.of(), Building.Stage.PLANNED, 0);
        b.adminComplete();
        s.buildings().add(b);
    }

    @Test
    void theFarmComesOnceTheHamletsTwoHousesStand() {
        WorldSim w = world(61, FISHER, SMALL, MEDIUM, BIG, FIELD);
        Settlement s = village(w, FOREST_BEACH); // 10 moradores
        Blueprints bp = w.blueprints();
        assertEquals(BuildingFunction.HOUSING, SettlementPlanner.need(s, bp, 10, GOBLIN).orElseThrow().function(), "sem cama: casa primeiro");
        done(s, FISHER);
        done(s, SMALL);
        // 2 camas para 10, mas a Aldeia pede 2 casas e a plantação: com as 2 casas de pé, a plantação vem antes de mais casas.
        assertEquals(BuildingFunction.FARM, SettlementPlanner.need(s, bp, 10, GOBLIN).orElseThrow().function(),
                "com as 2 casas da Aldeia, a plantação");
        done(s, FIELD);
        assertEquals(BuildingFunction.HOUSING, SettlementPlanner.need(s, bp, 10, GOBLIN).orElseThrow().function(), "depois, camas para todos");
    }

    @Test
    void aSmallVillagePicksTheCheapestBedsNotTheBiggestNewHouse() {
        WorldSim w = world(62, FISHER, SMALL, MEDIUM, BIG, FIELD);
        Settlement s = village(w, FOREST_BEACH);
        done(s, FISHER);
        done(s, SMALL);
        done(s, FIELD);
        var b = SettlementPlanner.next(s, w.blueprints(), 10, GOBLIN, p -> true, new java.util.SplittableRandom(1), 0).orElseThrow();
        // Por cama: pequena 153 (já tem uma), média 177, grande 175, pescador 323 (já tem um). A média ou a grande
        // valem a pena por cama; a do pescador, nunca antes delas.
        assertNotEquals(FISHER.id(), b.plan(), "o pescador custa 323 blocos por uma cama");
        s.buildings().remove(b);
        // Vila nova: a primeira casa é a mais barata por cama, não a do pescador (prioridade 0).
        Settlement t = settlement(w, "Nova", MOSSFANG_CLAN, 500, 0);
        t.setSurvey(FOREST_BEACH);
        for (int i = 0; i < 4; i++) resident(w, t, "n" + i, GOBLIN);
        var first = SettlementPlanner.next(t, w.blueprints(), 4, GOBLIN, p -> true, new java.util.SplittableRandom(2), 0).orElseThrow();
        assertEquals(SMALL.id(), first.plan(), "a primeira casa é a pequena (153 blocos por cama)");
    }

    /** A vila inteira rodando: quantos dias até a plantação ficar pronta e a ordem das obras. */
    @Test
    void theWholeVillageGetsItsFarmInTheFirstDays() {
        WorldSim w = world(63, FISHER, SMALL, MEDIUM, BIG, FIELD);
        Settlement s = village(w, FOREST_BEACH);
        int day = 0, farmDay = -1;
        for (; day < 20 && farmDay < 0; day++) {
            run(w, (long) day * SimTime.TICKS_PER_DAY + (day == 0 ? 0 : 1), (long) (day + 1) * SimTime.TICKS_PER_DAY);
            boolean farm = s.buildings().stream().anyMatch(b -> b.plan().equals(FIELD.id()) && b.stage() == Building.Stage.DONE);
            if (farm) farmDay = day + 1;
        }
        List<String> order = new ArrayList<>();
        for (Building b : s.buildings()) order.add(b.plan().path() + (b.stage() == Building.Stage.DONE ? "" : " (" + b.done() + "/" + b.steps() + ")"));
        System.out.println("plantação pronta no dia " + farmDay + "; obras em ordem: " + order + "; camas " + w.beds(s));
        assertTrue(farmDay > 0, "a plantação ficou pronta em 20 dias: " + order);
        assertTrue(farmDay <= 8, "a plantação sai na primeira semana (dia " + farmDay + "): " + order);
        assertTrue(order.indexOf("field") <= 2, "a plantação é das 3 primeiras obras: " + order);
    }

    /** Item 2.3: o rumo do líder muda a ordem das obras extras. */
    @Test
    void theLeadersAgendaChangesWhatComesNext() {
        BuildingPlan storage = plan("storage", BuildingFunction.STORAGE, 0, 0, 60, 0),
                tower = plan("tower", BuildingFunction.WATCHTOWER, 0, 0, 60, 60),
                market = plan("market", BuildingFunction.MARKET, 0, 0, 40, 0),
                library = plan("library", BuildingFunction.LIBRARY, 0, 0, 200, 100),
                workshop = plan("workshop", BuildingFunction.WORKSHOP, 0, 0, 100, 50);
        WorldSim w = world(64, SMALL, MEDIUM, FIELD, storage, tower, market, library, workshop);
        Settlement s = village(w, FOREST_BEACH); // 10 moradores
        s.setTier(dev.aetherfall.lwe.sim.settlement.SettlementTier.HAMLET);
        for (int i = 0; i < 4; i++) done(s, MEDIUM); // 12 camas
        done(s, FIELD);
        done(s, workshop);
        Blueprints bp = w.blueprints();
        java.util.function.Function<java.util.Optional<dev.aetherfall.lwe.sim.leader.Agenda>, BuildingFunction> next = a ->
                SettlementPlanner.need(s, bp, 10, GOBLIN, new SettlementPlanner.Context(0, 0, a)).orElseThrow().function();
        assertEquals(BuildingFunction.STORAGE, next.apply(java.util.Optional.empty()), "sem líder: a ordem de sempre");
        assertEquals(BuildingFunction.WATCHTOWER, next.apply(java.util.Optional.of(dev.aetherfall.lwe.sim.leader.Agenda.WARLIKE)), "guerreiro: torre");
        assertEquals(BuildingFunction.MARKET, next.apply(java.util.Optional.of(dev.aetherfall.lwe.sim.leader.Agenda.MERCHANT)), "comerciante: mercado");
        assertEquals(BuildingFunction.WATCHTOWER, next.apply(java.util.Optional.of(dev.aetherfall.lwe.sim.leader.Agenda.EXPLORER)),
                "explorador com 10 moradores: torre para ver longe (biblioteca só com 12)");
        assertEquals(BuildingFunction.HOUSING, next.apply(java.util.Optional.of(dev.aetherfall.lwe.sim.leader.Agenda.BUILDER)),
                "construtor: casas para gente nova antes do depósito");
        // Vila antiga adotada: as camas que ela já tinha contam na escolha da obra (antes só no comando de informação).
        Settlement old = settlement(w, "Antiga", MOSSFANG_CLAN, 900, 0);
        old.setSurvey(FOREST_BEACH);
        for (int i = 0; i < 5; i++) resident(w, old, "a" + i, GOBLIN);
        assertEquals(BuildingFunction.HOUSING, SettlementPlanner.need(old, bp, 5, GOBLIN, SettlementPlanner.Context.NONE).orElseThrow().function());
        assertNotEquals(BuildingFunction.HOUSING, SettlementPlanner.need(old, bp, 5, GOBLIN,
                new SettlementPlanner.Context(8, 3, java.util.Optional.empty())).orElseThrow().function(), "8 camas antigas: nada de casa");
    }
}
