package dev.arcanum.irons.tuning;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IronManaCostContextTest {
    private static final String FIREBALL = "arcanum_irons:fireball";

    @Test
    void matchesBothIdAndLevelAndEvaluatesBaseOnlyWhenNeeded() {
        assertEquals(60, IronManaCostContext.currentCost(FIREBALL, 1, () -> 60));
        try (var ignored = IronManaCostContext.open(FIREBALL, 1, 90)) {
            assertEquals(90, IronManaCostContext.currentCost(FIREBALL, 1, () -> fail("Base should stay lazy")));
            assertEquals(75, IronManaCostContext.currentCost(FIREBALL, 2, () -> 75));
            assertEquals(40, IronManaCostContext.currentCost("irons_spellbooks:fireball", 1, () -> 40));
        }
        assertTrue(IronManaCostContext.current().isEmpty());
    }

    @Test
    void nestedExceptionRestoresOuterContextAndThenRemovesIt() {
        String value = IronManaCostContext.withCost(FIREBALL, 1, 90, () -> {
            assertThrows(IllegalStateException.class, () -> IronManaCostContext.withCost(FIREBALL, 1, 120, () -> {
                assertEquals(120, IronManaCostContext.currentCost(FIREBALL, 1, () -> 60));
                throw new IllegalStateException("Expected test failure");
            }));
            assertEquals(90, IronManaCostContext.currentCost(FIREBALL, 1, () -> 60));
            return "restored";
        });
        assertEquals("restored", value);
        assertTrue(IronManaCostContext.current().isEmpty());
    }

    @Test
    void snapshotRejectsInvalidIdLevelAndNegativeCost() {
        assertThrows(IllegalArgumentException.class, () -> IronManaCostContext.open("Fireball", 1, 60));
        assertThrows(IllegalArgumentException.class, () -> IronManaCostContext.open(FIREBALL, 0, 60));
        assertThrows(IllegalArgumentException.class, () -> IronManaCostContext.open(FIREBALL, 1, -1));
        try (var ignored = IronManaCostContext.open(FIREBALL, 1, 0)) {
            assertEquals(0, IronManaCostContext.currentCost(FIREBALL, 1, () -> 60));
        }
        assertTrue(IronManaCostContext.current().isEmpty());
    }

    @Test
    void outOfOrderClosingFailsWithoutLosingTheActiveScope() {
        var outer = IronManaCostContext.open(FIREBALL, 1, 90);
        try (var inner = IronManaCostContext.open(FIREBALL, 1, 120)) {
            assertThrows(IllegalStateException.class, outer::close);
            assertEquals(120, IronManaCostContext.currentCost(FIREBALL, 1, () -> 60));
        } finally {
            outer.close();
        }
        outer.close();
        assertTrue(IronManaCostContext.current().isEmpty());
    }
}
