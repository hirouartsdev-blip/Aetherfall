package dev.aetherfall.packfixes.csa;

import java.util.function.IntSupplier;

/** One deterministic config result per placement and config epoch. */
public final class CsaIntCache {
    private volatile Entry cached;

    public int get(IntSupplier original) {
        Object epoch = CsaConfigEpoch.current();
        Entry found = cached;
        if (epoch != null && found != null && found.epoch == epoch) return found.value;
        int value = original.getAsInt();
        // A read overlapping reload must never populate the next epoch's cache.
        if (CsaConfigEpoch.isCurrent(epoch)) cached = new Entry(epoch, value);
        return value;
    }

    private record Entry(Object epoch, int value) {}
}
