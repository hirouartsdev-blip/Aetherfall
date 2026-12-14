package dev.arcanum.irons.tuning;

import java.util.Objects;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Scoped cost lookup for a spell's native getManaCost(level) call. Spell IDs are
 * plain namespaced strings; this class has no Minecraft or Iron's dependency.
 */
public final class IronManaCostContext {
    private static final Pattern SPELL_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
    private static final ThreadLocal<Snapshot> CURRENT = new ThreadLocal<>();

    public static Scope open(String spellId, int level, int manaCost) {
        Snapshot installed = new Snapshot(spellId, level, manaCost);
        Scope scope = new Scope(Thread.currentThread(), CURRENT.get(), installed);
        CURRENT.set(installed);
        return scope;
    }

    public static <T> T withCost(String spellId, int level, int manaCost, Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        try (Scope ignored = open(spellId, level, manaCost)) {
            return action.get();
        }
    }

    public static int currentCost(String spellId, int level, IntSupplier baseCost) {
        Objects.requireNonNull(spellId, "spellId");
        Objects.requireNonNull(baseCost, "baseCost");
        Snapshot current = CURRENT.get();
        return current != null && current.spellId().equals(spellId) && current.level() == level
                ? current.manaCost() : baseCost.getAsInt();
    }

    public static Optional<Snapshot> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    public record Snapshot(String spellId, int level, int manaCost) {
        public Snapshot {
            if (spellId == null || !SPELL_ID.matcher(spellId).matches()) {
                throw new IllegalArgumentException("spellId must be a namespaced lowercase ID");
            }
            if (level < 1) {
                throw new IllegalArgumentException("Spell level must be positive");
            }
            if (manaCost < 0) {
                throw new IllegalArgumentException("Mana cost must be nonnegative");
            }
        }
    }

    /** Scopes must close on their creating thread, in reverse opening order. */
    public static final class Scope implements AutoCloseable {
        private final Thread owner;
        private final Snapshot previous;
        private final Snapshot installed;
        private boolean closed;

        private Scope(Thread owner, Snapshot previous, Snapshot installed) {
            this.owner = owner;
            this.previous = previous;
            this.installed = installed;
        }

        @Override
        public void close() {
            if (Thread.currentThread() != owner) {
                throw new IllegalStateException("Mana cost scope must close on its creating thread");
            }
            if (closed) {
                return;
            }
            if (CURRENT.get() != installed) {
                throw new IllegalStateException("Mana cost scopes must close in reverse opening order");
            }
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
            closed = true;
        }
    }

    private IronManaCostContext() {
    }
}
