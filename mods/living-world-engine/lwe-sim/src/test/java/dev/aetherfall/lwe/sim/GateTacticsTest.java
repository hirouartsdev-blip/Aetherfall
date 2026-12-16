package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.combat.CombatStyle;
import dev.aetherfall.lwe.sim.combat.GateTactics;
import dev.aetherfall.lwe.sim.combat.GateTactics.State;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GateTacticsTest {
    @Test
    void gateStateFromItsBlocks() {
        assertEquals(State.CLOSED, GateTactics.state(6, 0, 0));
        assertEquals(State.OPEN, GateTactics.state(6, 0, 6));
        assertEquals(State.CLOSED, GateTactics.state(6, 2, 0), "um pouco danificado ainda segura");
        assertEquals(State.BROKEN, GateTactics.state(6, 3, 0));
        assertEquals(State.BROKEN, GateTactics.state(0, 0, 0), "sem blocos = abertura");
    }

    @Test
    void behindAClosedGateInTheGapWhenItIsOpen() {
        var closed = GateTactics.posts(State.CLOSED, 3, 6);
        assertTrue(closed.stream().allMatch(p -> p.depth() <= -2), "todos atrás do portão fechado");
        var open = GateTactics.posts(State.BROKEN, 3, 6);
        assertEquals(3, open.stream().filter(p -> p.depth() == 0).count(), "3 escudos no vão de 3 blocos");
        assertTrue(open.stream().allMatch(p -> Math.abs(p.along()) <= 1.5), "a parede fecha o vão, sem sobrar para os lados");
        assertTrue(open.stream().noneMatch(p -> GateTactics.outside(p.depth())), "ninguém sai pela abertura");
    }

    @Test
    void ogresBreakGatesFasterAndGoblinsLookForAnotherWay() {
        assertEquals(4, GateTactics.hitPower(true, false));
        assertEquals(2, GateTactics.hitPower(false, true));
        assertEquals(1, GateTactics.hitPower(false, false));
        assertEquals(36, GateTactics.hp(6));
        assertTrue(GateTactics.breaksGates(CombatStyle.BRUTE));
        assertTrue(GateTactics.breaksGates(CombatStyle.AGGRESSIVE));
        assertFalse(GateTactics.breaksGates(CombatStyle.SWARM));
    }
}
