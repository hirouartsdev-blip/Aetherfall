package dev.arcanum.irons.tuning;

import java.util.Map;
import java.util.Set;

/** Approved Crush multipliers; acquisition range is distinct from impact size. */
public record CrushTuning(double size, double range) {
    public static final CrushTuning DEFAULT = new CrushTuning(1.0, 1.0);
    private static final Set<String> NAMES = Set.of("size", "range");

    public CrushTuning {
        FireballTuning validated = new FireballTuning(size, 1.0, range);
        size = validated.size();
        range = validated.range();
    }

    public static CrushTuning fromMap(Map<String, ? extends Number> values) {
        if (values == null || !values.keySet().equals(NAMES)) {
            throw new IllegalArgumentException("Crush tuning requires exactly size and range");
        }
        Number size = values.get("size");
        Number range = values.get("range");
        if (size == null || range == null) {
            throw new IllegalArgumentException("Crush tuning values must be numeric and non-null");
        }
        return new CrushTuning(size.doubleValue(), range.doubleValue());
    }

    public Map<String, Double> toMap() {
        return Map.of("size", size, "range", range);
    }
}
