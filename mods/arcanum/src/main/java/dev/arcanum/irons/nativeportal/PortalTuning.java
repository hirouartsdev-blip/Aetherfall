package dev.arcanum.irons.nativeportal;

import java.util.Map;
import java.util.Set;

/** Amplifies the native opening without changing range, lifetime, pairing or mana. */
public record PortalTuning(double size) {
    public static final double MIN = 1.0, MAX = 3.0, STEP = 0.1;
    public static final PortalTuning DEFAULT = new PortalTuning(1.0);

    public PortalTuning {
        if (!Double.isFinite(size) || size < MIN || size > MAX
                || Math.abs(size * 10.0 - Math.rint(size * 10.0)) > 1.0e-9)
            throw new IllegalArgumentException("Portal size must be between 1 and 3 in increments of 0.1");
        size = Math.rint(size * 10.0) / 10.0;
    }

    public static PortalTuning fromMap(Map<String, ? extends Number> values) {
        if (values == null || !values.keySet().equals(Set.of("size")) || values.get("size") == null)
            throw new IllegalArgumentException("Portal tuning requires exactly size");
        return new PortalTuning(values.get("size").doubleValue());
    }

    public static PortalTuning fromFloat(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Portal size must be finite");
        double decimal = Math.rint(value * 10.0) / 10.0;
        if (Math.abs(value - decimal) > 2.0 * Math.ulp(value))
            throw new IllegalArgumentException("Portal size does not match its step");
        return new PortalTuning(decimal);
    }

    public Map<String, Double> toMap() { return Map.of("size", size); }
}
