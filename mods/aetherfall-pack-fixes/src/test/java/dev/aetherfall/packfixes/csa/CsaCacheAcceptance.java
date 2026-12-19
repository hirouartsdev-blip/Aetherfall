package dev.aetherfall.packfixes.csa;

import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Standalone acceptance checks; no Minecraft process or world is opened. */
public final class CsaCacheAcceptance {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        beforeRegistration();
        cachedNativeResultAndInvalidation();
        nestedAndFailedMutation();
        reloadDuringInFlightRead();
        concurrentMutation();
        placementParity();
        operationCount();
        System.out.println("CSA_CACHE_ACCEPTANCE PASS assertions=" + assertions);
    }

    private static void beforeRegistration() {
        CsaIntCache cache = new CsaIntCache();
        AtomicInteger calls = new AtomicInteger();
        eq(1, cache.get(calls::incrementAndGet), "first unregistered read");
        eq(2, cache.get(calls::incrementAndGet), "unregistered reads must not cache");
    }

    private static void cachedNativeResultAndInvalidation() {
        Object spec = new Object();
        CsaConfigEpoch.registerSpec(spec);
        CsaIntCache cache = new CsaIntCache();
        AtomicInteger calls = new AtomicInteger();
        eq(1, cache.get(calls::incrementAndGet), "first native result");
        eq(1, cache.get(calls::incrementAndGet), "memoized native result");
        boolean other = CsaConfigEpoch.beginMutation(new Object());
        CsaConfigEpoch.endMutation(other);
        eq(1, cache.get(calls::incrementAndGet), "unrelated spec must not invalidate");
        mutate(spec, () -> {});
        eq(2, cache.get(calls::incrementAndGet), "direct set/clearCache invalidation");
        eq(2, cache.get(calls::incrementAndGet), "new epoch memoization");
    }

    private static void nestedAndFailedMutation() {
        Object spec = new Object();
        CsaConfigEpoch.registerSpec(spec);
        CsaIntCache cache = new CsaIntCache();
        AtomicInteger calls = new AtomicInteger();
        boolean outer = CsaConfigEpoch.beginMutation(spec);
        boolean inner = CsaConfigEpoch.beginMutation(spec);
        eq(1, cache.get(calls::incrementAndGet), "read during write bypasses cache");
        CsaConfigEpoch.endMutation(inner);
        eq(2, cache.get(calls::incrementAndGet), "nested end does not resume caching");
        CsaConfigEpoch.endMutation(outer);
        eq(3, cache.get(calls::incrementAndGet), "outer end resumes caching");
        eq(3, cache.get(calls::incrementAndGet), "outer result cached");
        try {
            mutate(spec, () -> { throw new IllegalStateException("simulated native failure"); });
            throw new AssertionError("exception was not preserved");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().equals("simulated native failure"), "native exception preserved");
        }
        eq(4, cache.get(calls::incrementAndGet), "failed mutation releases disabled epoch");
    }

    private static void reloadDuringInFlightRead() throws Exception {
        Object spec = new Object();
        CsaConfigEpoch.registerSpec(spec);
        CsaIntCache cache = new CsaIntCache();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService worker = Executors.newSingleThreadExecutor()) {
            Future<Integer> stale = worker.submit(() -> cache.get(() -> {
                entered.countDown();
                await(release);
                return 11;
            }));
            check(entered.await(5, TimeUnit.SECONDS), "native reader started");
            mutate(spec, () -> {});
            eq(22, cache.get(() -> 22), "new epoch stores new result");
            release.countDown();
            eq(11, stale.get(5, TimeUnit.SECONDS), "in-flight native behavior retained");
            eq(22, cache.get(() -> 33), "in-flight old read cannot poison current epoch");
        }
    }

    private static void concurrentMutation() throws Exception {
        Object spec = new Object();
        CsaConfigEpoch.registerSpec(spec);
        CsaIntCache cache = new CsaIntCache();
        AtomicInteger live = new AtomicInteger();
        try (ExecutorService workers = Executors.newFixedThreadPool(5)) {
            Future<?>[] reads = new Future[4];
            for (int i = 0; i < reads.length; i++) reads[i] = workers.submit(() -> {
                for (int n = 0; n < 50_000; n++) {
                    int result = cache.get(live::get);
                    if (result < 0 || result > 10_000) throw new AssertionError("impossible native value");
                }
            });
            Future<?> writes = workers.submit(() -> {
                for (int n = 1; n <= 10_000; n++) {
                    int next = n;
                    mutate(spec, () -> live.set(next));
                }
            });
            writes.get(10, TimeUnit.SECONDS);
            for (Future<?> read : reads) read.get(10, TimeUnit.SECONDS);
        }
        eq(10_000, cache.get(live::get), "stable result after concurrent reloads");
    }

    private static void placementParity() {
        Object spec = new Object();
        CsaConfigEpoch.registerSpec(spec);
        Random cases = new Random(0xA37E2FA11L);
        CsaIntCache spacing = new CsaIntCache();
        CsaIntCache separation = new CsaIntCache();
        // This independent model follows the inspected CSA bytecode and vanilla LegacyRandomSource.
        // Production delegates all math and RNG to the original methods; only these two results cache.
        for (int revision = 0; revision < 1000; revision++) {
            int rawSpacing = 1 + cases.nextInt(4096);
            int rawSeparation = cases.nextInt(4096);
            int fallbackSpacing = 2 + cases.nextInt(1000);
            int fallbackSeparation = cases.nextInt(fallbackSpacing);
            int weight = cases.nextInt(15);
            double global = revision % 10 == 0 ? 0 : cases.nextDouble() * 12;
            double multiplier = revision % 13 == 0 ? 0 : cases.nextDouble() * 12;
            mutate(spec, () -> {});
            int resolvedSpacing = rawSpacing <= rawSeparation ? fallbackSpacing : rawSpacing;
            int resolvedSeparation = rawSpacing <= rawSeparation ? fallbackSeparation : rawSeparation;
            int baselineSpacing = effectiveSpacing(resolvedSpacing, resolvedSeparation, weight, global, multiplier);
            for (int i = 0; i < 128; i++) {
                int cachedSpacing = spacing.get(() -> effectiveSpacing(resolvedSpacing, resolvedSeparation, weight, global, multiplier));
                int cachedSeparation = separation.get(() -> resolvedSeparation);
                eq(baselineSpacing, cachedSpacing, "spacing native formula parity");
                eq(resolvedSeparation, cachedSeparation, "separation fallback parity");
                long seed = cases.nextLong();
                int x = cases.nextInt();
                int z = cases.nextInt();
                int salt = cases.nextInt();
                for (boolean triangular : new boolean[]{false, true}) {
                    long before = potentialChunk(seed, x, z, salt, baselineSpacing, resolvedSeparation, triangular);
                    long after = potentialChunk(seed, x, z, salt, cachedSpacing, cachedSeparation, triangular);
                    check(before == after, "seed/chunk/RNG spread parity");
                }
            }
        }
    }

    private static int effectiveSpacing(int spacing, int separation, int weight, double global, double multiplier) {
        double factor = global * multiplier * Math.max(1, weight);
        if (factor <= 0) return Math.max(separation + 1, spacing);
        int adjusted = (int) Math.round(spacing / factor);
        return Math.max(separation + 1, Math.max(1, adjusted));
    }

    private static long potentialChunk(long seed, int x, int z, int salt, int spacing, int separation, boolean triangular) {
        int regionX = Math.floorDiv(x, spacing);
        int regionZ = Math.floorDiv(z, spacing);
        long featureSeed = (long) regionX * 341873128712L + (long) regionZ * 132897987541L + seed + salt;
        Random legacy = new Random(featureSeed);
        int range = spacing - separation;
        int offsetX = triangular ? (legacy.nextInt(range) + legacy.nextInt(range)) / 2 : legacy.nextInt(range);
        int offsetZ = triangular ? (legacy.nextInt(range) + legacy.nextInt(range)) / 2 : legacy.nextInt(range);
        int chunkX = regionX * spacing + offsetX;
        int chunkZ = regionZ * spacing + offsetZ;
        return (long) chunkX & 0xFFFFFFFFL | ((long) chunkZ & 0xFFFFFFFFL) << 32;
    }

    private static void operationCount() {
        Object spec = new Object();
        CsaConfigEpoch.registerSpec(spec);
        CsaIntCache spacing = new CsaIntCache();
        CsaIntCache separation = new CsaIntCache();
        AtomicInteger nativeSpacing = new AtomicInteger();
        AtomicInteger nativeSeparation = new AtomicInteger();
        for (int i = 0; i < 1_000_000; i++) {
            spacing.get(() -> { nativeSpacing.incrementAndGet(); return 150; });
            separation.get(() -> { nativeSeparation.incrementAndGet(); return 2; });
        }
        eq(1, nativeSpacing.get(), "one native spacing compute per placement/revision");
        eq(1, nativeSeparation.get(), "one native separation compute per placement/revision");
        mutate(spec, () -> {});
        spacing.get(() -> { nativeSpacing.incrementAndGet(); return 160; });
        separation.get(() -> { nativeSeparation.incrementAndGet(); return 3; });
        eq(2, nativeSpacing.get(), "native spacing recomputed after reload");
        eq(2, nativeSeparation.get(), "native separation recomputed after reload");
        System.out.println("CSA_OPERATION_COUNT candidates=1000000 baselineNativeCalls=2000000 cachedNativeCalls=2");
    }

    private static void mutate(Object spec, Runnable action) {
        boolean tracked = CsaConfigEpoch.beginMutation(spec);
        try { action.run(); }
        finally { CsaConfigEpoch.endMutation(tracked); }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new AssertionError("latch timeout");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }

    private static void eq(int expected, int actual, String message) {
        check(expected == actual, message + ": expected=" + expected + " actual=" + actual);
    }

    private static void check(boolean passed, String message) {
        assertions++;
        if (!passed) throw new AssertionError(message);
    }
}
