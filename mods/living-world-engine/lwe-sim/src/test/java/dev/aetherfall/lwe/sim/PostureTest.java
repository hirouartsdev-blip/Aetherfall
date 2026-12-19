package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.combat.Posture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Quem defende e quem ataca. */
class PostureTest {
    @Test
    void emCasaDefendeNaTerraDoOutroAtaca() {
        assertEquals(Posture.DEFEND, Posture.of(true, false, 6));
        assertEquals(Posture.ATTACK, Posture.of(false, true, 6));
    }

    @Test
    void longeDeTudoOuNaDivisaEhEncontro() {
        assertEquals(Posture.MEET, Posture.of(false, false, 6));
        assertEquals(Posture.MEET, Posture.of(true, true, 6));
    }

    @Test
    void umInimigoSozinhoNaoEhCerco() {
        assertEquals(Posture.MEET, Posture.of(true, false, 1));
        assertEquals(Posture.DEFEND, Posture.of(true, false, 3));
    }

    @Test
    void defesaSaiQuandoSoSobramAtiradores() {
        assertTrue(Posture.sally(6, 0, 3, 8));
    }

    @Test
    void defesaComMuitaGenteEsperaOAtaqueQuebrar() {
        // 12 contra 4 desde o começo: ainda espera.
        assertFalse(Posture.sally(12, 4, 0, 4));
        // O ataque perdeu metade: sai.
        assertTrue(Posture.sally(12, 2, 0, 4));
        // Perdeu metade, mas a vila não tem o dobro: segura.
        assertFalse(Posture.sally(3, 3, 0, 6));
        // Atirador conta meio.
        assertTrue(Posture.sally(8, 2, 2, Posture.weight(5, 2)));
    }

    @Test
    void semInimigoNaoSai() {
        assertFalse(Posture.sally(6, 0, 0, 4));
    }
}
