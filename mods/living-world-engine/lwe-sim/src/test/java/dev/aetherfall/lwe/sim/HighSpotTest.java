package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.combat.HighSpot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HighSpotTest {
    @Test
    void higherAndCloserIsBetterButOnlyUpToEnough() {
        double low = HighSpot.score(4, 5, 12, false, false, true);
        double high = HighSpot.score(9, 5, 12, false, false, true);
        double far = HighSpot.score(9, 14, 12, false, false, true);
        assertTrue(high > low);
        assertTrue(high > far, "subir longe vale menos");
        assertEquals(HighSpot.score(12, 5, 12, false, false, true), HighSpot.score(30, 5, 12, false, false, true), 1e-9);
    }

    @Test
    void wallSpotsArePreferredAndBadSpotsAreRefused() {
        assertTrue(HighSpot.score(6, 8, 12, true, false, true) > HighSpot.score(8, 6, 12, false, false, true), "ameia do muro primeiro");
        assertEquals(Double.NEGATIVE_INFINITY, HighSpot.score(2, 1, 12, false, false, true), "baixo demais");
        assertEquals(Double.NEGATIVE_INFINITY, HighSpot.score(8, 1, 3, false, false, true), "inimigo em cima do lugar");
        assertEquals(Double.NEGATIVE_INFINITY, HighSpot.score(8, 1, 12, false, true, true), "outro atirador já está lá");
        assertEquals(Double.NEGATIVE_INFINITY, HighSpot.score(8, 1, 12, false, false, false), "de lá não alcança");
    }

    @Test
    void leavesWhenTakenOrOutOfAmmo() {
        assertTrue(HighSpot.leave(2, false));
        assertTrue(HighSpot.leave(20, true));
        assertFalse(HighSpot.leave(8, false));
    }
}
