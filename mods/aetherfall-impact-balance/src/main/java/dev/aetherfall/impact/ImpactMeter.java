package dev.aetherfall.impact;

import java.util.Objects;

/** Server-side impact accumulation, independent of Minecraft and its damage types. */
public final class ImpactMeter {
    private static final double TICKS_PER_SECOND = 20.0;

    public record Settings(double capacity, double damageMultiplier, double immediateDamage,
                           int decayDelayTicks, double decayPerSecond, int recoveryGraceTicks) {
        public Settings {
            requirePositiveFinite(capacity, "capacity");
            requireNonnegativeFinite(damageMultiplier, "damageMultiplier");
            requirePositiveFinite(immediateDamage, "immediateDamage");
            requireNonnegativeFinite(decayPerSecond, "decayPerSecond");
            if (decayDelayTicks < 0) {
                throw new IllegalArgumentException("decayDelayTicks must be nonnegative");
            }
            if (recoveryGraceTicks < 0) {
                throw new IllegalArgumentException("recoveryGraceTicks must be nonnegative");
            }
        }

        private static void requirePositiveFinite(double value, String name) {
            if (!Double.isFinite(value) || value <= 0.0) {
                throw new IllegalArgumentException(name + " must be positive and finite");
            }
        }

        private static void requireNonnegativeFinite(double value, String name) {
            if (!Double.isFinite(value) || value < 0.0) {
                throw new IllegalArgumentException(name + " must be nonnegative and finite");
            }
        }
    }

    private final Settings settings;
    private double value;
    private double impactAnchorValue;
    private boolean clockInitialized;
    private long lastTick;
    private long lastImpactTick;
    private boolean graceActive;
    private long graceStartTick;

    public ImpactMeter(Settings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    /**
     * Applies a confirmed impact and reports whether it should cause a ragdoll.
     * The caller acknowledges a successful ragdoll through {@link #triggered(long)}.
     * Invalid damage does not accumulate or force a ragdoll.
     */
    public boolean hit(double damage, long tick, boolean forceImmediate) {
        tick(tick);
        if (!Double.isFinite(damage) || damage <= 0.0 || graceActive) {
            return false;
        }

        lastImpactTick = lastTick;
        if (forceImmediate || damage >= settings.immediateDamage()) {
            value = settings.capacity();
            impactAnchorValue = value;
            return true;
        }

        // A finite hit can overflow when multiplied; saturation still means a full meter.
        value = Math.min(settings.capacity(), value + damage * settings.damageMultiplier());
        impactAnchorValue = value;
        return value >= settings.capacity();
    }

    /** Advances decay with a monotonic 20 Hz game clock, regardless of polling frequency. */
    public void tick(long tick) {
        if (!clockInitialized) {
            clockInitialized = true;
            lastTick = tick;
            lastImpactTick = tick;
            return;
        }
        if (tick <= lastTick) {
            return;
        }

        if (graceActive && elapsedTicks(graceStartTick, tick) >= settings.recoveryGraceTicks()) {
            graceActive = false;
        }

        if (value > 0.0 && settings.decayPerSecond() > 0.0) {
            long decayStartsAt = saturatedAdd(lastImpactTick, settings.decayDelayTicks());
            if (tick > decayStartsAt) {
                double decay = elapsedTicks(decayStartsAt, tick)
                        * (settings.decayPerSecond() / TICKS_PER_SECOND);
                // Recompute from the latest impact, so decimal decay rates cannot drift
                // across frequent observations and change an exact ragdoll threshold.
                value = Math.max(0.0, impactAnchorValue - decay);
            }
        }
        lastTick = tick;
    }

    /** Clears the meter and starts the configured immunity, also usable on standing up. */
    public void triggered(long tick) {
        tick(tick);
        value = 0.0;
        impactAnchorValue = 0.0;
        lastImpactTick = lastTick;
        graceStartTick = lastTick;
        graceActive = settings.recoveryGraceTicks() > 0;
    }

    /** Clears both impact and immunity; the next observation establishes a fresh clock. */
    public void clear() {
        value = 0.0;
        impactAnchorValue = 0.0;
        clockInitialized = false;
        lastTick = 0L;
        lastImpactTick = 0L;
        graceActive = false;
        graceStartTick = 0L;
    }

    public double value() {
        return value;
    }

    /** A meter below its threshold cannot display as completely full. */
    public int percent() {
        return (int) Math.max(0.0, Math.min(100.0, Math.floor(value / settings.capacity() * 100.0)));
    }

    private static long saturatedAdd(long tick, int offset) {
        return tick > Long.MAX_VALUE - offset ? Long.MAX_VALUE : tick + offset;
    }

    private static double elapsedTicks(long from, long to) {
        long difference = to - from;
        // Subtract as integers for accurate adjacent ticks near Long.MAX_VALUE.
        // Only use floating-point subtraction when the positive span overflows long.
        return difference >= 0L ? difference : (double) to - (double) from;
    }
}
