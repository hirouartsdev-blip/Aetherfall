package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.magic.Circle;
import dev.aetherfall.lwe.sim.magic.ManaPool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Mana dos magos: custo real, esgotamento, descanso. */
class ManaTest {
    @Test
    void spendingExhaustsAndRestRestores() {
        ManaPool m = new ManaPool();
        Circle c = Circle.APPRENTICE;
        assertEquals(100f, m.mana(c));
        int casts = 0;
        while (m.pay(c, 30)) casts++;
        assertEquals(3, casts, "100 de mana pagam 3 magias de 30");
        assertTrue(m.exhaust());
        assertFalse(m.canPay(c, 1), "esgotado não lança nem a mais barata");
        m.tick(c, ManaPool.Rest.FIGHTING, 30);
        assertTrue(m.exhausted(), "em luta a mana volta devagar: ainda esgotado depois de 30 s");
        m.tick(c, ManaPool.Rest.AWAKE, 10);
        assertFalse(m.exhausted(), "descansando, volta a lutar com metade da reserva");
        assertTrue(m.mana(c) >= 50);
    }

    @Test
    void scarceRuleMatchesThePlayerEconomy() {
        ManaPool.setRule(ManaPool.Rule.SCARCE);
        try {
            ManaPool m = new ManaPool();
            Circle c = Circle.APPRENTICE;
            m.pay(c, 100);
            m.tick(c, ManaPool.Rest.FIGHTING, 8 * 3600);
            assertEquals(100f, m.mana(c), 0.01f, "reserva vazia enche em 8 horas reais, como a do jogador");
            assertEquals(12.5f * 2 / 3600f, ManaPool.regen(c, ManaPool.Rest.SLEEPING), 1e-6f, "dormindo: 2×");
        } finally {
            ManaPool.setRule(ManaPool.Rule.FAST);
        }
    }

    @Test
    void higherCirclesHaveMoreAndSleepIsFastest() {
        assertTrue(ManaPool.max(Circle.ARCHMAGE) > ManaPool.max(Circle.MAGE));
        for (Circle c : Circle.values()) {
            assertTrue(ManaPool.regen(c, ManaPool.Rest.SLEEPING) > ManaPool.regen(c, ManaPool.Rest.AWAKE));
            assertTrue(ManaPool.regen(c, ManaPool.Rest.AWAKE) > ManaPool.regen(c, ManaPool.Rest.FIGHTING));
        }
        ManaPool m = new ManaPool();
        m.tick(Circle.MAGE, ManaPool.Rest.SLEEPING, 1000);
        assertEquals(ManaPool.max(Circle.MAGE), m.mana(Circle.MAGE), "nunca passa do máximo");
    }
}
