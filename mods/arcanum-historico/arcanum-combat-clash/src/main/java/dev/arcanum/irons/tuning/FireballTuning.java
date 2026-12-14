package dev.arcanum.irons.tuning;

import java.util.Map;
import java.util.Set;

/**
 * Approved Arcanum Fireball multipliers. These bounds are a pilot contract,
 * not limits supplied by Iron's Spells.
 */
public record FireballTuning(double size, double speed, double range) {
    public static final FireballTuning DEFAULT = new FireballTuning(1.0, 1.0, 1.0);
    public static final double STEP = 0.1;

    private static final Set<String> NAMES = Set.of("size", "speed", "range");
    private static final Map<String, Parameter> PARAMETERS = Map.of(
            "size", new Parameter(0.5, 2.0, STEP, 1.0),
            "speed", new Parameter(0.5, 2.0, STEP, 1.0),
            "range", new Parameter(0.5, 3.0, STEP, 1.0));

    public FireballTuning {
        size = validate("size", size, 2.0);
        speed = validate("speed", speed, 2.0);
        range = validate("range", range, 3.0);
    }

    public static Map<String, Parameter> parameters() {
        return PARAMETERS;
    }

    /** Rejects missing, extra, null, non-finite, out-of-range and off-step values. */
    public static FireballTuning fromMap(Map<String, ? extends Number> values) {
        if (values == null || !values.keySet().equals(NAMES)) {
            throw new IllegalArgumentException("Fireball tuning requires exactly size, speed and range");
        }
        return new FireballTuning(number(values, "size"), number(values, "speed"), number(values, "range"));
    }

    public Map<String, Double> toMap() {
        return Map.of("size", size, "speed", speed, "range", range);
    }

    private static double number(Map<String, ? extends Number> values, String name) {
        Number value = values.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Missing numeric Fireball parameter: " + name);
        }
        return value.doubleValue();
    }

    private static double validate(String name, double value, double maximum) {
        if (!Double.isFinite(value) || value < 0.5 || value > maximum) {
            throw new IllegalArgumentException(name + " must be finite and between 0.5 and " + maximum);
        }
        double tenths = value * 10.0;
        double nearest = Math.rint(tenths);
        // Only decimal representation noise is accepted; requests are never clamped.
        if (Math.abs(tenths - nearest) > 1.0e-9) {
            throw new IllegalArgumentException(name + " must use increments of 0.1");
        }
        return nearest / 10.0;
    }

    public record Parameter(double min, double max, double step, double defaultValue) {
    }
}
