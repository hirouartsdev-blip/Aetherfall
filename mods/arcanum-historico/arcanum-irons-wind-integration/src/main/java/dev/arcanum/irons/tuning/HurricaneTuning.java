package dev.arcanum.irons.tuning;

import java.util.Map;

/** Approved multipliers shared by Hurricane and Fire Hurricane. */
public record HurricaneTuning(double size, double speed, double range) {
    public static final HurricaneTuning DEFAULT = new HurricaneTuning(1.0, 1.0, 1.0);

    public HurricaneTuning {
        FireballTuning validated = new FireballTuning(size, speed, range);
        size = validated.size();
        speed = validated.speed();
        range = validated.range();
    }

    public static HurricaneTuning fromMap(Map<String, ? extends Number> values) {
        FireballTuning validated = FireballTuning.fromMap(values);
        return new HurricaneTuning(validated.size(), validated.speed(), validated.range());
    }

    public Map<String, Double> toMap() {
        return Map.of("size", size, "speed", speed, "range", range);
    }
}
