package dev.aetherfall.packfixes.csa;

/** Tracks only Create Structures Arise's spec; no world or placement data is retained. */
public final class CsaConfigEpoch {
    private static final Object LOCK = new Object();
    private static volatile Object csaSpec;
    private static volatile Object epoch;
    private static int writers;

    private CsaConfigEpoch() {}

    public static void registerSpec(Object spec) {
        if (spec == null) throw new IllegalArgumentException("CSA spec must not be null");
        synchronized (LOCK) {
            csaSpec = spec;
            epoch = writers == 0 ? new Object() : null;
        }
    }

    /** A null token disables memoization while config values are being changed. */
    public static Object current() {
        return epoch;
    }

    public static boolean isCurrent(Object token) {
        return token != null && token == epoch;
    }

    /** Called around native ConfigValue.set and clearCache, including reload/unload. */
    public static boolean beginMutation(Object spec) {
        if (spec == null || spec != csaSpec) return false;
        synchronized (LOCK) {
            if (spec != csaSpec) return false;
            writers++;
            epoch = null;
            return true;
        }
    }

    public static void endMutation(boolean tracked) {
        if (!tracked) return;
        synchronized (LOCK) {
            if (writers <= 0) throw new IllegalStateException("Unbalanced CSA config mutation");
            if (--writers == 0) epoch = new Object();
        }
    }
}
