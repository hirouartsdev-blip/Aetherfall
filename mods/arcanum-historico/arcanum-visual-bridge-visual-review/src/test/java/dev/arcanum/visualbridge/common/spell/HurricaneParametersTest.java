package dev.arcanum.visualbridge.common.spell;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HurricaneParametersTest {
    @Test void ordinaryAndModeratelyAugmentedSpellsRemainAvailableInitially() {
        assertTrue(new HurricaneParameters(1, 3, 10, 200).allowedAt(1));
        assertTrue(new HurricaneParameters(1.5, 5, 14.5, 300).allowedAt(1));
    }
    @Test void AreaAndStrengthHaveIndependentMasteryRequirements() {
        var wideWeak = new HurricaneParameters(1, 10, 24, 200);
        assertFalse(wideWeak.allowedAt(1)); assertEquals(9, wideWeak.requiredMastery());
        var narrowStrong = new HurricaneParameters(4, 3, 10, 200);
        assertEquals(17, narrowStrong.requiredMastery());
        assertEquals(3, narrowStrong.radius()); // Unlocking power does not enlarge the selected recipe.
    }
    @Test void highMasteryPermitsLargeBriefAndSmallLastingVariants() {
        assertTrue(new HurricaneParameters(4, 24, 48, 200).allowedAt(20));
        assertTrue(new HurricaneParameters(1, 3, 10, 2400).allowedAt(20));
        assertFalse(new HurricaneParameters(1, 3, 10, 2400).allowedAt(16));
    }
    @Test void invalidEditorOrNetworkValuesCannotCreateUnboundedFields() {
        assertThrows(IllegalArgumentException.class, () -> new HurricaneParameters(Double.NaN, 3, 10, 200));
        assertThrows(IllegalArgumentException.class, () -> new HurricaneParameters(1, Double.POSITIVE_INFINITY, 10, 200));
        assertThrows(IllegalArgumentException.class, () -> new HurricaneParameters(1, 3, 10, -1));
        assertThrows(IllegalArgumentException.class, () -> new HurricaneParameters(1, 300, 10, 200));
    }
}
