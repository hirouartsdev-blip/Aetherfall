package dev.arcanum.visualbridge.progression;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ManaCostPolicyTest {
    private static final String PROJECTILE = "ars_nouveau:glyph_projectile";
    private static final String HURRICANE = "arcanum_visual_bridge:glyph_hurricane";
    private static final String IGNITE = "ars_nouveau:glyph_ignite";
    private static final String AMPLIFY = "ars_nouveau:glyph_amplify";

    @Test void exactConcreteRecipeOverridesFallbackOnce() {
        var recipe = List.of(PROJECTILE, HURRICANE, IGNITE);
        var rules = List.of(PROJECTILE + "," + HURRICANE + "," + IGNITE + "=1.25");
        double multiplier = ManaCostPolicy.multiplierFor(recipe, rules, 2.0);
        assertEquals(1.25, multiplier);
        assertEquals(132, ManaRules.configuredCost(105, 0, 0, 0, 0.5, multiplier));
    }
    @Test void modifiersStayWithTheirOwnerAndRepeatedCopiesRemainSignificant() {
        var rules = List.of(PROJECTILE + "," + HURRICANE + "," + AMPLIFY + "," + AMPLIFY + "," + IGNITE + "=0.75");
        assertEquals(0.75, ManaCostPolicy.multiplierFor(List.of(PROJECTILE, HURRICANE, AMPLIFY, AMPLIFY, IGNITE), rules, 1));
        assertEquals(1, ManaCostPolicy.multiplierFor(List.of(PROJECTILE, HURRICANE, AMPLIFY, IGNITE), rules, 1));
        assertEquals(1, ManaCostPolicy.multiplierFor(List.of(PROJECTILE, HURRICANE, IGNITE, AMPLIFY, AMPLIFY), rules, 1));
    }
    @Test void unconfiguredRecipesKeepFallbackAndDuplicateRulesDoNotStack() {
        var recipe = List.of(PROJECTILE, HURRICANE);
        assertEquals(1.5, ManaCostPolicy.multiplierFor(recipe, List.of(), 1.5));
        assertEquals(0.5, ManaCostPolicy.multiplierFor(recipe,
                List.of(PROJECTILE + "," + HURRICANE + "=0.5", PROJECTILE + "," + HURRICANE + "=2"), 1));
    }
    @Test void malformedRulesAreRejectedAndNeverCreateAnImplicitMapping() {
        for (Object invalid : new Object[] {"", "hurricane=1", "ars_nouveau:glyph_projectile,*=2",
                PROJECTILE + ",=2", PROJECTILE + "=0", PROJECTILE + "=11", PROJECTILE + "=NaN",
                PROJECTILE + "=Infinity", PROJECTILE + "=1=2", 42}) assertFalse(ManaCostPolicy.validRule(invalid));
        assertEquals(1, ManaCostPolicy.multiplierFor(List.of(PROJECTILE), List.of(PROJECTILE + "=NaN"), 1));
    }
    @Test void whitespaceAndBoundariesAreAccepted() {
        assertTrue(ManaCostPolicy.validRule(" " + PROJECTILE + " , " + HURRICANE + " = 0.1 "));
        assertTrue(ManaCostPolicy.validRule(PROJECTILE + "=10"));
        assertEquals(0.1, ManaCostPolicy.multiplierFor(List.of(PROJECTILE, HURRICANE),
                List.of(" " + PROJECTILE + " , " + HURRICANE + " = 0.1 "), 1));
    }
}
