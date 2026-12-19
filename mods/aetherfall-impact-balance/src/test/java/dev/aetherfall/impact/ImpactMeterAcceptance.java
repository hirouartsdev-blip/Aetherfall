package dev.aetherfall.impact;

/** Executable acceptance tests requiring only the JDK, with no game startup. */
public final class ImpactMeterAcceptance {
    private static final ImpactMeter.Settings DEFAULTS =
            new ImpactMeter.Settings(20.0, 1.0, 12.0, 20, 10.0, 30);
    private static int checks;

    public static void main(String[] args) {
        isolatedImpactDecaysAfterDelay();
        burstImpactsAccumulate();
        spacedHitsSettleBeforeAccumulating();
        fullMeterAndImmediateImpacts();
        graceAppliesAfterRagdollAndStanding();
        malformedDamageCannotCauseRagdoll();
        settingsRejectMalformedValues();
        zeroDecayAndMultiplierAreDefined();
        clockNeverMovesBackwards();
        largeClockSpansAreSafe();
        clearStartsAFreshLife();
        pollingFrequencyDoesNotChangeResults();
        shippedDecimalDecayHasTheSameExactThreshold();
        replayIsDeterministic();
        System.out.println("ImpactMeter acceptance: " + checks + " checks passed.");
    }

    private static void isolatedImpactDecaysAfterDelay() {
        ImpactMeter meter = meter();
        check(!meter.hit(6.0, 100L, false), "An ordinary hit must not knock down immediately");
        close(6.0, meter.value(), "A confirmed hit adds its actual damage");
        equal(30, meter.percent(), "The HUD reports accumulated impact");
        meter.tick(120L);
        close(6.0, meter.value(), "Decay must not start before the one-second delay ends");
        meter.tick(121L);
        close(5.5, meter.value(), "Decay starts on the first tick after the delay");
        meter.tick(132L);
        close(0.0, meter.value(), "An isolated six-point impact drains in 0.6 seconds");
        meter.tick(200L);
        equal(0, meter.percent(), "The meter cannot become negative after emptying");
    }

    private static void burstImpactsAccumulate() {
        ImpactMeter meter = meter();
        check(!meter.hit(6.0, 0L, false), "Burst hit one");
        check(!meter.hit(6.0, 10L, false), "Burst hit two");
        check(!meter.hit(6.0, 20L, false), "Burst hit three");
        close(18.0, meter.value(), "Fast hits accumulate within the decay delay");
        check(meter.hit(2.0, 20L, false), "A repeated hit in the same tick can reach the threshold");
        close(20.0, meter.value(), "The accumulated threshold is inclusive");
        equal(100, meter.percent(), "The threshold displays a full meter");
        meter.tick(40L);
        close(20.0, meter.value(), "The newest hit restarts the quiet-period delay");
        meter.tick(80L);
        close(0.0, meter.value(), "A full bar drains two seconds after its quiet-period delay");
    }

    private static void spacedHitsSettleBeforeAccumulating() {
        ImpactMeter meter = meter();
        meter.hit(6.0, 0L, false);
        check(!meter.hit(6.0, 30L, false), "Spaced impacts should not retain expired impact");
        close(7.0, meter.value(), "A hit first settles five points of decay");
        meter.tick(50L);
        close(7.0, meter.value(), "The second impact restarts the decay delay");
        meter.tick(64L);
        close(0.0, meter.value(), "Spaced damage still decays completely");
        check(!meter.hit(6.0, 100L, false), "Fully separated impacts stay below the threshold");
        close(6.0, meter.value(), "A drained bar starts with only the new impact");
    }

    private static void fullMeterAndImmediateImpacts() {
        ImpactMeter below = meter();
        below.hit(10.0, 0L, false);
        check(!below.hit(9.99, 0L, false), "A value below capacity cannot trigger");
        equal(99, below.percent(), "A nearly full meter does not misrepresent the threshold");
        check(below.hit(0.01, 0L, false), "Exact accumulated capacity triggers");

        ImpactMeter immediate = meter();
        check(immediate.hit(12.0, 0L, false), "The immediate-impact threshold is inclusive");
        close(20.0, immediate.value(), "An immediate impact fills the HUD before acknowledgment");
        immediate.triggered(0L);
        close(0.0, immediate.value(), "A confirmed ragdoll clears the accumulated impact");

        ImpactMeter highFall = meter();
        check(highFall.hit(1.0, 0L, true), "A confirmed high fall can force immediate ragdoll");
        equal(100, highFall.percent(), "Forced impacts saturate rather than exceed the meter");

        ImpactMeter overflow = new ImpactMeter(
                new ImpactMeter.Settings(20.0, Double.MAX_VALUE, Double.MAX_VALUE, 20, 10.0, 0));
        check(overflow.hit(2.0, 0L, false), "A finite impact with an overflowing product saturates safely");
        close(20.0, overflow.value(), "Overflow cannot escape the configured capacity");
    }

    private static void graceAppliesAfterRagdollAndStanding() {
        ImpactMeter meter = meter();
        meter.hit(12.0, 10L, false);
        meter.triggered(10L);
        check(!meter.hit(50.0, 10L, true), "Grace ignores same-tick damage and forced impacts");
        check(!meter.hit(11.0, 39L, false), "Grace includes its last protected tick");
        close(0.0, meter.value(), "Ignored grace damage does not secretly accumulate");
        check(!meter.hit(3.0, 40L, false), "Normal damage resumes at the exact grace boundary");
        close(3.0, meter.value(), "An ignored hit must not extend the grace window");

        meter.triggered(60L); // The controller also invokes this on standing up.
        check(!meter.hit(50.0, 89L, true), "Standing grants a fresh complete grace period");
        check(meter.hit(12.0, 90L, false), "Immediate impact resumes after standing grace expires");
    }

    private static void malformedDamageCannotCauseRagdoll() {
        ImpactMeter meter = meter();
        for (double damage : new double[]{0.0, -1.0, Double.NaN,
                Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            check(!meter.hit(damage, 0L, true), "Malformed or canceled damage cannot force ragdoll");
            close(0.0, meter.value(), "Malformed damage leaves an empty meter unchanged");
        }
        meter.hit(5.0, 0L, false);
        check(!meter.hit(Double.NaN, 30L, true), "Invalid damage never triggers an existing meter");
        close(0.0, meter.value(), "Even an invalid hit observation settles prior decay");
    }

    private static void settingsRejectMalformedValues() {
        for (double value : new double[]{0.0, -1.0, Double.NaN,
                Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            invalid(() -> new ImpactMeter.Settings(value, 1.0, 12.0, 20, 10.0, 30), "capacity");
            invalid(() -> new ImpactMeter.Settings(20.0, 1.0, value, 20, 10.0, 30), "immediateDamage");
        }
        for (double value : new double[]{-1.0, Double.NaN,
                Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            invalid(() -> new ImpactMeter.Settings(20.0, value, 12.0, 20, 10.0, 30), "damageMultiplier");
            invalid(() -> new ImpactMeter.Settings(20.0, 1.0, 12.0, 20, value, 30), "decayPerSecond");
        }
        invalid(() -> new ImpactMeter.Settings(20.0, 1.0, 12.0, -1, 10.0, 30), "decayDelayTicks");
        invalid(() -> new ImpactMeter.Settings(20.0, 1.0, 12.0, 20, 10.0, -1), "recoveryGraceTicks");
        try {
            new ImpactMeter(null);
            throw new AssertionError("A null settings record must be rejected");
        } catch (NullPointerException expected) {
            checks++;
        }
    }

    private static void zeroDecayAndMultiplierAreDefined() {
        ImpactMeter noDecay = new ImpactMeter(new ImpactMeter.Settings(20.0, 1.0, 12.0, 0, 0.0, 0));
        noDecay.hit(5.0, 0L, false);
        noDecay.tick(Long.MAX_VALUE);
        close(5.0, noDecay.value(), "Zero decay is explicitly supported");
        noDecay.triggered(Long.MAX_VALUE);
        check(noDecay.hit(12.0, Long.MAX_VALUE, false), "Zero grace protects no ticks");

        ImpactMeter noAccumulation = new ImpactMeter(new ImpactMeter.Settings(20.0, 0.0, 12.0, 0, 10.0, 0));
        check(!noAccumulation.hit(10.0, 0L, false), "Zero multiplier disables ordinary accumulation");
        close(0.0, noAccumulation.value(), "Zero multiplier does not add hidden impact");
        check(noAccumulation.hit(12.0, 0L, false), "Immediate impacts remain defined independently");
    }

    private static void clockNeverMovesBackwards() {
        ImpactMeter meter = meter();
        meter.hit(6.0, 100L, false);
        meter.tick(125L);
        close(3.5, meter.value(), "The forward observation applies decay");
        meter.tick(50L);
        close(3.5, meter.value(), "A stale observation cannot reverse decay");
        meter.hit(2.0, 80L, false);
        close(5.5, meter.value(), "An impact from a stale clock is applied at the established tick");
        meter.tick(145L);
        close(5.5, meter.value(), "A stale hit cannot move the quiet-period clock backwards");
        meter.tick(146L);
        close(5.0, meter.value(), "The next actual tick resumes decay normally");
        meter.triggered(90L);
        check(!meter.hit(12.0, 175L, false), "A stale reset also uses the monotonic clock");
        check(meter.hit(12.0, 176L, false), "The monotonic grace boundary is exact");
    }

    private static void largeClockSpansAreSafe() {
        ImpactMeter meter = meter();
        meter.hit(6.0, Long.MIN_VALUE, false);
        meter.tick(Long.MAX_VALUE);
        close(0.0, meter.value(), "A signed-long clock span cannot overflow into increasing impact");

        ImpactMeter nearLimit = meter();
        nearLimit.hit(6.0, Long.MAX_VALUE - 22L, false);
        nearLimit.tick(Long.MAX_VALUE - 1L);
        close(5.5, nearLimit.value(), "Adjacent large ticks retain integer precision");
        nearLimit.tick(Long.MAX_VALUE);
        close(5.0, nearLimit.value(), "The last representable tick remains correct");

        ImpactMeter delayPastLimit = meter();
        delayPastLimit.hit(6.0, Long.MAX_VALUE - 5L, false);
        delayPastLimit.tick(Long.MAX_VALUE);
        close(6.0, delayPastLimit.value(), "An overflowing delay cannot cause premature decay");

        ImpactMeter extremeDecay = new ImpactMeter(
                new ImpactMeter.Settings(20.0, 1.0, 12.0, 0, Double.MAX_VALUE, 0));
        extremeDecay.hit(6.0, Long.MIN_VALUE, false);
        extremeDecay.tick(Long.MAX_VALUE);
        close(0.0, extremeDecay.value(), "An overflowing decay product safely empties the meter");
    }

    private static void clearStartsAFreshLife() {
        ImpactMeter meter = meter();
        meter.triggered(1000L);
        meter.clear();
        equal(0, meter.percent(), "Clearing removes any displayed impact");
        check(!meter.hit(6.0, 0L, false), "A new life may establish a lower world clock");
        close(6.0, meter.value(), "Clearing removes grace as well as the old clock");
        meter.tick(21L);
        close(5.5, meter.value(), "The fresh life uses its own quiet-period clock");
    }

    private static void pollingFrequencyDoesNotChangeResults() {
        ImpactMeter coarse = meter();
        ImpactMeter fine = meter();
        long lastTick = 0L;
        long[] hits = {0L, 7L, 39L, 59L, 92L, 140L};
        for (int i = 0; i < hits.length; i++) {
            long hitTick = hits[i];
            for (long tick = lastTick; tick <= hitTick; tick++) {
                fine.tick(tick);
            }
            boolean fineTrigger = fine.hit(2.3 + i * 0.2, hitTick, false);
            boolean coarseTrigger = coarse.hit(2.3 + i * 0.2, hitTick, false);
            check(fineTrigger == coarseTrigger, "Polling frequency must not change ragdoll decisions");
            close(coarse.value(), fine.value(), "Settling impacts makes coarse and fine polling agree");
            lastTick = hitTick;
        }
        coarse.tick(200L);
        for (long tick = lastTick; tick <= 200L; tick++) {
            fine.tick(tick);
        }
        close(coarse.value(), fine.value(), "Final decay is independent of tick polling frequency");
    }

    private static void replayIsDeterministic() {
        ImpactMeter first = meter();
        ImpactMeter second = meter();
        long random = 0xA37E2F1L;
        long tick = 0L;
        for (int i = 0; i < 250; i++) {
            random = random * 6364136223846793005L + 1442695040888963407L;
            tick += (random >>> 57) & 31L;
            double damage = 1.0 + ((random >>> 48) & 15L);
            boolean force = (random & 63L) == 0L;
            boolean firstTrigger = first.hit(damage, tick, force);
            boolean secondTrigger = second.hit(damage, tick, force);
            check(firstTrigger == secondTrigger, "A replay must make identical ragdoll decisions");
            close(first.value(), second.value(), "A replay must produce identical accumulated impact");
            if (firstTrigger) {
                first.triggered(tick);
                second.triggered(tick);
            }
        }
    }

    private static void shippedDecimalDecayHasTheSameExactThreshold() {
        var settings = new ImpactMeter.Settings(16.0, 1.0, 12.0, 20, 8.0, 30);
        ImpactMeter coarse = new ImpactMeter(settings);
        ImpactMeter fine = new ImpactMeter(settings);
        check(!coarse.hit(10.0, 0L, false), "The shipped capacity tolerates an ordinary ten-point hit");
        check(!fine.hit(10.0, 0L, false), "Fine polling starts with the same hit");
        coarse.tick(40L);
        for (long tick = 1L; tick <= 40L; tick++) {
            fine.tick(tick);
        }
        check(Double.doubleToLongBits(coarse.value()) == Double.doubleToLongBits(fine.value()),
                "Decimal decay must produce exactly the same remaining impact at any polling frequency");
        check(coarse.value() == 2.0, "Twenty ticks at eight points per second leave exactly two points");
        check(!coarse.hit(7.0, 40L, false), "The first additional hit stays below capacity");
        check(!fine.hit(7.0, 40L, false), "Fine polling cannot change the first additional hit");
        check(coarse.hit(7.0, 40L, false), "The second hit reaches the exact shipped capacity");
        check(fine.hit(7.0, 40L, false), "Decimal rounding cannot suppress the exact threshold after fine polling");
        equal(100, coarse.percent(), "The shipped threshold displays full under coarse polling");
        equal(100, fine.percent(), "The shipped threshold displays full under fine polling");
        check(coarse.value() == fine.value(), "Threshold values remain exactly identical");
    }

    private static ImpactMeter meter() {
        return new ImpactMeter(DEFAULTS);
    }

    private static void invalid(Runnable action, String settingName) {
        try {
            action.run();
            throw new AssertionError("Malformed " + settingName + " must be rejected");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains(settingName), "Settings errors identify the invalid field");
        }
    }

    private static void close(double expected, double actual, String message) {
        check(Double.isFinite(actual) && Math.abs(expected - actual) <= 1.0e-9,
                message + ": expected " + expected + ", got " + actual);
    }

    private static void equal(int expected, int actual, String message) {
        check(expected == actual, message + ": expected " + expected + ", got " + actual);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
