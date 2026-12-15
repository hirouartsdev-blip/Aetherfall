package dev.arcanum.irons.nativeaddons;

/** Rounding happens once at the native integer boundary, retaining every neutral default. */
public final class NativeAddonValues {
    private NativeAddonValues() {}

    public static int ticks(int nativeValue, double factor) {
        if (factor == 1.0 || nativeValue <= 0) return nativeValue;
        return (int) Math.clamp(Math.round(nativeValue * factor), 1L, Integer.MAX_VALUE);
    }
}
