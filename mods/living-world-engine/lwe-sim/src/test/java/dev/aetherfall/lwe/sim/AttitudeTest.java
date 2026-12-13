package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Mind;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Attitude;
import dev.aetherfall.lwe.sim.persona.AttitudeContext;
import dev.aetherfall.lwe.sim.persona.AttitudeDecider;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AttitudeTest {
    static final Subject PLAYER = Subject.player(UUID.randomUUID());
    static final AttitudeContext ORDERED_TO_ATTACK = new AttitudeContext(true, false, false, true, 0.2f);

    @Test
    void enemyOfTheFactionButFriendOfTheGoblinHeSaved() {
        Personality goblin = Personality.neutral().with(Trait.LOYALTY, 0.35f).with(Trait.EMPATHY, 0.6f);
        Mind m = new Mind();
        m.remember(Episode.witnessed(Deed.SAVED_MY_LIFE, PLAYER, Closeness.SELF, 0, null, 1), goblin, 0);
        Opinion o = m.opinionOf(PLAYER, goblin, 1000);
        Attitude a = AttitudeDecider.decide(goblin, o, ORDERED_TO_ATTACK).attitude();
        assertNotEquals(Attitude.ATTACK, a, "o Goblin salvo se recusa a atacar mesmo sob ordem");
    }

    @Test
    void loyalSoldierWithoutHistoryFollowsOrders() {
        Personality soldier = Personality.neutral().with(Trait.LOYALTY, 0.9f).with(Trait.COURAGE, 0.7f).with(Trait.AGGRESSION, 0.6f);
        assertEquals(Attitude.ATTACK, AttitudeDecider.decide(soldier, Opinion.NONE, ORDERED_TO_ATTACK).attitude());
    }

    @Test
    void cowardFleesFromSomeoneWhoHurtHim() {
        Personality coward = Personality.neutral().with(Trait.COURAGE, 0.1f).with(Trait.AGGRESSION, 0.2f);
        Mind m = new Mind();
        m.remember(Episode.witnessed(Deed.ATTACKED_ME, PLAYER, Closeness.SELF, 0, null, 1.5f), coward, 0);
        AttitudeContext ctx = new AttitudeContext(false, false, true, false, 0.8f);
        assertEquals(Attitude.FLEE, AttitudeDecider.decide(coward, m.opinionOf(PLAYER, coward, 10), ctx).attitude());
    }

    @Test
    void honestTraderGetsTrade() {
        Personality merchant = Personality.neutral().with(Trait.SOCIABILITY, 0.8f);
        Mind m = new Mind();
        for (int i = 0; i < 4; i++) {
            m.remember(Episode.witnessed(Deed.TRADED_HONESTLY, PLAYER, Closeness.SELF, i * 30_000L, null, 1), merchant, i * 30_000L);
        }
        Attitude a = AttitudeDecider.decide(merchant, m.opinionOf(PLAYER, merchant, 130_000), AttitudeContext.CALM).attitude();
        assertTrue(a == Attitude.TRADE || a == Attitude.HELP, a.toString());
    }
}
