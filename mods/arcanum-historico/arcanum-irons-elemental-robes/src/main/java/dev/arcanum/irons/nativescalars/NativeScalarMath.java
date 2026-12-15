package dev.arcanum.irons.nativescalars;

/** Pure arithmetic shared by real native getter hooks and acceptance checks. */
public final class NativeScalarMath {
    public static float floating(float original, double multiplier) {
        // Returning the native value verbatim at 1× preserves all rounding,
        // signed zero, and mod configuration behavior of an unedited spell.
        if (multiplier == 1.0 || !Double.isFinite(multiplier) || multiplier <= 0 || !Float.isFinite(original)) return original;
        double value = original * multiplier;
        return (float) Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, value));
    }

    public static double decimal(double original, double multiplier) {
        if (multiplier == 1.0 || !Double.isFinite(multiplier) || multiplier <= 0 || !Double.isFinite(original)) return original;
        double value = original * multiplier;
        return Double.isFinite(value) ? value : Math.copySign(Double.MAX_VALUE, value);
    }

    public static int integer(int original, double multiplier, int ceiling, int floor) {
        if (multiplier == 1.0 || !Double.isFinite(multiplier) || multiplier <= 0) return original;
        // Do not reduce an already larger configured native value merely because
        // a bound intended for ordinary built-in values is lower than that value.
        long effectiveCeiling = Math.max(ceiling, original);
        long rounded = Math.round(original * multiplier);
        return (int) Math.max(floor, Math.min(effectiveCeiling, rounded));
    }

    /** Native effect amplifier 0 represents level 1, so multiply level, not zero. */
    public static int amplifier(int original, double multiplier) {
        if (multiplier == 1.0 || !Double.isFinite(multiplier) || multiplier <= 0) return original;
        long level = Math.round(((long) original + 1) * multiplier);
        return (int) Math.max(0, Math.min(Math.max(255, original), level - 1));
    }

    private NativeScalarMath() { }
}
