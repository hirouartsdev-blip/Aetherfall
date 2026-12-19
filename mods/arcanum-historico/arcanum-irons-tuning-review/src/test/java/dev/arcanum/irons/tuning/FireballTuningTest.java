package dev.arcanum.irons.tuning;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FireballTuningTest {
    @Test
    void defaultsRoundTripAndDescriptorsMatchTheContract() {
        assertEquals(new FireballTuning(1, 1, 1), FireballTuning.DEFAULT);
        assertEquals(FireballTuning.DEFAULT, FireballTuning.fromMap(FireballTuning.DEFAULT.toMap()));
        assertEquals(new FireballTuning.Parameter(0.5, 2, 0.1, 1), FireballTuning.parameters().get("size"));
        assertEquals(new FireballTuning.Parameter(0.5, 2, 0.1, 1), FireballTuning.parameters().get("speed"));
        assertEquals(new FireballTuning.Parameter(0.5, 3, 0.1, 1), FireballTuning.parameters().get("range"));
        assertThrows(UnsupportedOperationException.class, () -> FireballTuning.DEFAULT.toMap().put("size", 2.0));
    }

    @Test
    void acceptsEndpointsAndRejectsNonFiniteOutOfRangeAndOffStepValues() {
        assertEquals(0.5, new FireballTuning(0.5, 0.5, 0.5).size());
        assertEquals(3, new FireballTuning(2, 2, 3).range());
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.49, 2.1, 1.05}) {
            assertThrows(IllegalArgumentException.class, () -> new FireballTuning(invalid, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new FireballTuning(1, invalid, 1));
        }
        assertThrows(IllegalArgumentException.class, () -> new FireballTuning(1, 1, 3.1));
        assertThrows(IllegalArgumentException.class, () -> new FireballTuning(1, 1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new FireballTuning(0.49999999999, 1, 1));
    }

    @Test
    void requestRequiresExactlyTheSupportedNamesAndNonNullValues() {
        assertThrows(IllegalArgumentException.class, () -> FireballTuning.fromMap(null));
        assertThrows(IllegalArgumentException.class, () -> FireballTuning.fromMap(Map.of("size", 1, "speed", 1)));
        assertThrows(IllegalArgumentException.class, () -> FireballTuning.fromMap(Map.of("size", 1, "speed", 1, "range", 1, "damage", 1)));
        Map<String, Double> request = new HashMap<>(FireballTuning.DEFAULT.toMap());
        request.put("range", null);
        assertThrows(IllegalArgumentException.class, () -> FireballTuning.fromMap(request));
    }
}
