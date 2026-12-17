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
    void neverInTheGapInsideBackOrOutsideInFront() {
        for (State st : State.values()) {
            var inside = GateTactics.posts(st, true, 3, 8);
            assertTrue(inside.stream().allMatch(p -> p.depth() <= -GateTactics.INSIDE_LINE), "com portão: fila lá dentro, para trás");
            assertTrue(inside.stream().anyMatch(p -> Math.abs(p.along()) > 2), "a fila é mais larga que o vão");
        }
        var outside = GateTactics.posts(State.BROKEN, false, 3, 6);
        assertTrue(outside.stream().allMatch(p -> p.depth() >= GateTactics.OUTSIDE_LINE), "sem portão: fila do lado de fora");
        assertTrue(GateTactics.posts(State.OPEN, true, 3, 10).stream().noneMatch(p -> Math.abs(p.depth()) < 2), "ninguém no vão");
        // Sem dois no mesmo lugar.
        var ps = GateTactics.posts(State.CLOSED, true, 3, 12);
        assertEquals(ps.size(), ps.stream().distinct().count());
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
