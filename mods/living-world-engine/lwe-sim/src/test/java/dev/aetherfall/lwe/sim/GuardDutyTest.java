package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.guard.GuardDuty;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.Schedule;
import dev.aetherfall.lwe.sim.life.WorkKind;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GuardDutyTest {
    @Test
    void guardsSpreadAroundTheRingAndNeverShareAPoint() {
        for (int count = 1; count <= GuardDuty.POINTS; count++) {
            for (long t = 0; t < GuardDuty.STEP_TICKS * 20; t += 97) {
                Set<Integer> seen = new HashSet<>();
                for (int i = 0; i < count; i++) assertTrue(seen.add(GuardDuty.patrolPoint(i, count, t)), "dois guardas no mesmo ponto");
            }
        }
        // Dois guardas: sempre em lados opostos.
        for (long t = 0; t < 5000; t += 50) {
            int a = GuardDuty.patrolPoint(0, 2, t), b = GuardDuty.patrolPoint(1, 2, t);
            assertEquals(GuardDuty.POINTS / 2, Math.floorMod(b - a, GuardDuty.POINTS));
        }
    }

    @Test
    void theRoundWalksTheWholeRing() {
        Set<Integer> visited = new HashSet<>();
        for (long t = 0; t < GuardDuty.STEP_TICKS * GuardDuty.POINTS; t += GuardDuty.STEP_TICKS) visited.add(GuardDuty.patrolPoint(0, 3, t));
        assertEquals(GuardDuty.POINTS, visited.size());
        // Fica no ponto durante o trecho inteiro.
        assertEquals(GuardDuty.patrolPoint(1, 3, 0), GuardDuty.patrolPoint(1, 3, GuardDuty.STEP_TICKS - 1));
    }

    @Test
    void ringPointsSitInsideTheVillage() {
        for (int p = 0; p < GuardDuty.POINTS; p++) {
            double[] xz = GuardDuty.pointXZ(100, -50, 24, p);
            double d = Math.hypot(xz[0] - 100, xz[1] + 50);
            assertEquals(18, d, 1e-9);
        }
        // Vila minúscula: o anel não cola no centro.
        double[] xz = GuardDuty.pointXZ(0, 0, 2, 0);
        assertEquals(4, Math.hypot(xz[0], xz[1]), 1e-9);
    }

    @Test
    void theIndexIsTheSameWhateverTheListOrder() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3);
        assertEquals(1, GuardDuty.indexOf(b, List.of(c, a, b)));
        assertEquals(1, GuardDuty.indexOf(b, List.of(a, b, c)));
        assertEquals(-1, GuardDuty.indexOf(UUID.randomUUID(), List.of(a, b, c)));
    }

    @Test
    void onlyTheClosestFreeGuardsAnswerTheAlarm() {
        double far = (GuardDuty.ALARM_RANGE + 1) * (GuardDuty.ALARM_RANGE + 1);
        double[] d = {100, 25, far, 9, 400};
        boolean[] busy = {false, false, false, true, false};
        // O 3 está ocupado e o 2 está longe demais: vão os dois mais perto entre os outros.
        assertEquals(List.of(1, 0), GuardDuty.responders(d, busy));
        assertEquals(List.of(), GuardDuty.responders(new double[] {far}, new boolean[] {false}));
    }

    @Test
    void retreatHasSlackSoTheGuardDoesNotFlicker() {
        assertFalse(GuardDuty.retreating(false, 0.5f));
        assertTrue(GuardDuty.retreating(false, 0.2f));
        assertTrue(GuardDuty.retreating(true, 0.4f)); // ainda sarando
        assertFalse(GuardDuty.retreating(true, 0.7f));
    }

    @Test
    void professionCodecReadsEliteFieldsAndKeepsOldFiles() {
        var old = ProfessionDef.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString("{\"id\":\"livingworld:guard\",\"work\":\"patrol\",\"armed\":true}")).getOrThrow();
        assertEquals(1f, old.combat());
        assertTrue(old.body().isEmpty());
        var champ = ProfessionDef.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString("{\"id\":\"livingworld:champion\",\"work\":\"patrol\",\"armed\":true,"
                        + "\"combat\":2.5,\"body\":\"livingworld:villager_champion\"}")).getOrThrow();
        assertEquals(2.5f, champ.combat());
        assertEquals(Key.lwe("villager_champion"), champ.body().orElseThrow());
        assertEquals(new ProfessionDef(Key.lwe("x"), WorkKind.HAUL, Schedule.DEFAULT, false).combat(), 1f);
    }
}
