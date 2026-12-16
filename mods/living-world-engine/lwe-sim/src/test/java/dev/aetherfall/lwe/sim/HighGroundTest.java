package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.combat.HighGround;
import dev.aetherfall.lwe.sim.combat.HighGround.Settings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HighGroundTest {
    private static final Settings S = Settings.DEFAULT;

    @Test
    void higherReachesFartherInProportionUpToTheLimit() {
        assertEquals(32, HighGround.range(32, 0, S), 1e-9, "no plano, alcance normal");
        assertEquals(32, HighGround.range(32, 1, S), 1e-9, "um degrau não conta");
        assertEquals(32 * 1.2, HighGround.range(32, 5, S), 1e-9, "5 blocos acima: +20%");
        assertEquals(32 * 1.4, HighGround.range(32, 10, S), 1e-9, "10 blocos acima: +40%");
        assertEquals(32 * 1.5, HighGround.range(32, 40, S), 1e-9, "no máximo +50%");
    }

    @Test
    void lowerReachesLessUpwards() {
        assertEquals(32 * 0.85, HighGround.range(32, -5, S), 1e-9, "5 blocos abaixo: -15%");
        assertEquals(32 * 0.7, HighGround.range(32, -30, S), 1e-9, "no máximo -30%");
        assertTrue(HighGround.range(20, 8, S) > HighGround.range(20, -8, S) * 1.5, "quem está no muro ganha de quem está embaixo");
    }

    @Test
    void canBeTurnedOffAndNeverGoesNegative() {
        assertEquals(20, HighGround.range(20, 30, Settings.OFF), 1e-9);
        assertEquals(20, HighGround.range(20, -30, Settings.OFF), 1e-9);
        assertTrue(HighGround.range(20, -100, new Settings(0, 0, 1, 5)) > 0, "perda limitada a 90%");
        assertEquals(1.5, S.maxFactor(), 1e-9);
    }
}
