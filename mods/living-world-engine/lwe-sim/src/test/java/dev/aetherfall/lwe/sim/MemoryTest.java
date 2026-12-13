package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.EpisodicMemory;
import dev.aetherfall.lwe.sim.memory.Forgiveness;
import dev.aetherfall.lwe.sim.memory.Mind;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.time.SimTime;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.FloatRange;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MemoryTest {
    static final Subject PLAYER = Subject.player(UUID.fromString("00000000-0000-0000-0000-00000000aaaa"));
    static final long DAY = SimTime.TICKS_PER_DAY;

    static Episode ep(Deed d, long tick, float intensity) {
        return Episode.witnessed(d, PLAYER, Closeness.SELF, tick, null, intensity);
    }

    static Personality p(float grudge, float empathy) {
        return Personality.neutral().with(Trait.GRUDGE, grudge).with(Trait.EMPATHY, empathy);
    }

    @Test
    void goodDeedsDoNotEraseBadOnes() {
        Personality pers = p(0.5f, 0.5f);
        Mind m = new Mind();
        m.remember(ep(Deed.ATTACKED_ME, 0, 1), pers, 0);
        for (int i = 1; i <= 5; i++) m.remember(ep(Deed.GAVE_GIFT, i * DAY, 1), pers, i * DAY);
        Opinion o = m.opinionOf(PLAYER, pers, 6 * DAY);
        assertTrue(o.gratitude() > 0.2, o.toString());
        assertTrue(o.resentment() > 0.1, "o ressentimento continua lá: " + o);
    }

    @Test
    void savedLifeGoblinRemembersForMonths() {
        Personality pers = p(0.5f, 0.5f);
        Mind m = new Mind();
        m.remember(ep(Deed.SAVED_MY_LIFE, 0, 1), pers, 0);
        Opinion after90 = m.opinionOf(PLAYER, pers, 90 * DAY);
        assertTrue(after90.gratitude() > 0.4, "lembrança gravada ainda forte após 90 dias: " + after90);
        Mind m2 = new Mind();
        m2.remember(ep(Deed.GAVE_GIFT, 0, 1), pers, 0);
        float giftNow = m2.opinionOf(PLAYER, pers, 0).gratitude();
        float giftLater = m2.opinionOf(PLAYER, pers, 90 * DAY).gratitude();
        assertTrue(giftLater < 0.3f * giftNow, "um presente comum perde mais de 70% do peso em 90 dias: " + giftNow + " → " + giftLater);
        assertTrue(after90.gratitude() > 5 * giftLater);
    }

    @Test
    void witnessingWeighsMoreThanHearsay() {
        Personality pers = Personality.neutral();
        Mind seen = new Mind(), heard = new Mind();
        seen.remember(ep(Deed.KILLED_KIN, 0, 1), pers, 0);
        heard.remember(Episode.heard(Deed.KILLED_KIN, PLAYER, Closeness.SELF, 0, null, 1, 0.4f), pers, 0);
        assertTrue(seen.opinionOf(PLAYER, pers, DAY).resentment() > heard.opinionOf(PLAYER, pers, DAY).resentment());
    }

    @Test
    void distantVictimMattersLessThanOwnFamily() {
        Personality pers = Personality.neutral();
        Mind kin = new Mind(), stranger = new Mind();
        kin.remember(Episode.witnessed(Deed.ATTACKED_ME, PLAYER, Closeness.KIN, 0, null, 1), pers, 0);
        stranger.remember(Episode.witnessed(Deed.ATTACKED_ME, PLAYER, Closeness.STRANGER, 0, null, 1), pers, 0);
        assertTrue(kin.opinionOf(PLAYER, pers, 0).resentment() > 3 * stranger.opinionOf(PLAYER, pers, 0).resentment());
    }

    @Test
    void repeatedOffenseSameDayReinforcesInsteadOfFlooding() {
        Personality pers = Personality.neutral();
        Mind m = new Mind();
        for (int i = 0; i < 20; i++) m.remember(ep(Deed.STOLE_FROM_ME, i * 100L, 1), pers, i * 100L);
        assertEquals(1, m.memory().size());
        assertEquals(19, m.memory().all().get(0).reinforcements());
    }

    @Test
    void engravedMemorySurvivesFloodOfTrivia() {
        Personality pers = Personality.neutral();
        EpisodicMemory mem = new EpisodicMemory(8);
        mem.remember(ep(Deed.SAVED_MY_LIFE, 0, 1), pers, 0);
        for (int i = 1; i <= 50; i++) {
            mem.remember(Episode.witnessed(Deed.MET, Subject.persona(new UUID(0, i)), Closeness.SELF, i * DAY, null, 1), pers, i * DAY);
        }
        assertEquals(8, mem.size());
        assertTrue(mem.all().stream().anyMatch(e -> e.deed() == Deed.SAVED_MY_LIFE));
    }

    @Test
    void grudgeHoldersForgetSlower() {
        Personality forgiving = p(0.05f, 0.5f), spiteful = p(0.95f, 0.5f);
        Mind a = new Mind(), b = new Mind();
        a.remember(ep(Deed.STOLE_FROM_ME, 0, 1), forgiving, 0);
        b.remember(ep(Deed.STOLE_FROM_ME, 0, 1), spiteful, 0);
        long later = 30 * DAY;
        assertTrue(b.opinionOf(PLAYER, spiteful, later).resentment() > 2 * a.opinionOf(PLAYER, forgiving, later).resentment());
    }

    @Test
    void forgivenessNeedsReparationOrTimeAndNeverErases() {
        Personality pers = p(0.4f, 0.7f);
        Mind m = new Mind();
        m.remember(ep(Deed.GAVE_GIFT, 0, 1), pers, 0); // bondade ANTERIOR não conta
        m.remember(ep(Deed.ATTACKED_ME, DAY, 1), pers, DAY);
        assertEquals(0f, Forgiveness.consider(m, PLAYER, pers, 2 * DAY), "logo depois do ataque, sem reparação: não perdoa");

        for (int i = 3; i <= 5; i++) m.remember(ep(Deed.HELPED_KIN, i * DAY, 1), pers, i * DAY);
        Opinion before = m.opinionOf(PLAYER, pers, 6 * DAY);
        float amount = Forgiveness.consider(m, PLAYER, pers, 6 * DAY);
        assertTrue(amount > 0, "depois de reparar, perdoa");
        Opinion after = m.opinionOf(PLAYER, pers, 6 * DAY);
        assertTrue(after.resentment() < before.resentment());

        for (int i = 0; i < 50; i++) Forgiveness.consider(m, PLAYER, pers, 6 * DAY);
        assertTrue(m.memory().all().stream().allMatch(e -> e.forgiven() <= Episode.MAX_FORGIVEN));
        assertTrue(m.memory().all().stream().anyMatch(e -> e.deed() == Deed.ATTACKED_ME), "a lembrança continua existindo");
        assertTrue(m.opinionOf(PLAYER, pers, 6 * DAY).resentment() > 0, "perdoar não é esquecer");
    }

    // --------------------------------------------------------------- propriedades

    @Provide
    Arbitrary<List<Episode>> histories() {
        Arbitrary<Episode> one = Combinators.combine(
                Arbitraries.of(Deed.class),
                Arbitraries.longs().between(0, 200 * DAY),
                Arbitraries.floats().between(0, 2),
                Arbitraries.floats().between(0, 1),
                Arbitraries.of(Closeness.class)
        ).as((d, t, i, f, c) -> Episode.heard(d, PLAYER, c, t, null, i, f));
        return one.list().ofMaxSize(80);
    }

    @Property(tries = 300)
    void opinionAlwaysWithinBounds(@ForAll("histories") List<Episode> history,
                                   @ForAll @FloatRange(min = 0, max = 1) float grudge,
                                   @ForAll @FloatRange(min = 0, max = 1) float empathy,
                                   @ForAll @FloatRange(min = 0, max = 1) float courage) {
        Personality pers = p(grudge, empathy).with(Trait.COURAGE, courage);
        Mind m = new Mind(new EpisodicMemory(16));
        long now = 0;
        for (Episode e : history) {
            now = Math.max(now, e.tick());
            m.remember(e, pers, now);
            assertTrue(m.memory().size() <= 16);
        }
        Opinion o = m.opinionOf(PLAYER, pers, now);
        for (float v : new float[]{o.trust(), o.respect()}) assertTrue(v >= -1 && v <= 1, o.toString());
        for (float v : new float[]{o.fear(), o.gratitude(), o.resentment(), o.familiarity()}) assertTrue(v >= 0 && v <= 1, o.toString());
    }

    @Property(tries = 200)
    void resentmentNeverGrowsWithTimeAlone(@ForAll("histories") List<Episode> history,
                                            @ForAll @IntRange(min = 1, max = 400) int laterDays) {
        Personality pers = Personality.neutral();
        Mind m = new Mind(new EpisodicMemory(64));
        long now = 0;
        for (Episode e : history) {
            now = Math.max(now, e.tick());
            m.remember(e, pers, now);
        }
        float before = m.opinionOf(PLAYER, pers, now).resentment();
        float after = m.opinionOf(PLAYER, pers, now + laterDays * DAY).resentment();
        assertTrue(after <= before + 1e-6, before + " → " + after);
    }

    @Property(tries = 200)
    void moreOffensesNeverMeanLessResentment(@ForAll @IntRange(min = 1, max = 10) int n) {
        Personality pers = Personality.neutral();
        Mind few = new Mind(), many = new Mind();
        for (int i = 0; i < n; i++) few.remember(ep(Deed.ATTACKED_ME, i * DAY * 2, 1), pers, i * DAY * 2);
        for (int i = 0; i < n + 1; i++) many.remember(ep(Deed.ATTACKED_ME, i * DAY * 2, 1), pers, i * DAY * 2);
        long t = (n + 1) * DAY * 2;
        assertTrue(many.opinionOf(PLAYER, pers, t).resentment() >= few.opinionOf(PLAYER, pers, t).resentment() - 1e-6);
    }

    @Test
    void mindRoundTripsThroughCodec() {
        Personality pers = Personality.neutral();
        Mind m = new Mind();
        m.remember(ep(Deed.SAVED_MY_LIFE, 5, 1.2f), pers, 5);
        m.remember(Episode.heard(Deed.KILLED_KIN, Subject.faction(Fixtures.PILLAGER_LEGION), Closeness.FACTION, 9, Fixtures.at(3, 4), 1, 0.5f), pers, 9);
        var json = Mind.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, m).getOrThrow();
        Mind back = Mind.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(m.memory().all(), back.memory().all());
        assertEquals(Map.of(), Map.of());
    }
}
