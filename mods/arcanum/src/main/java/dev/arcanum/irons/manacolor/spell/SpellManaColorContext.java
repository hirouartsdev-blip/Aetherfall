package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;

/**
 * Scoped ownership of one native cast/effect; absence never resolves to the local player's color.
 * A suppressed scope (blood magic) hides every outer color and blocks owner/profile fallbacks.
 */
public final class SpellManaColorContext {
    private static final ThreadLocal<Deque<Scope>> COLORS = ThreadLocal.withInitial(ArrayDeque::new);
    public static Optional<ManaCastColor> current() {
        Scope top = COLORS.get().peek();
        return top == null || top.color == null ? Optional.empty() : Optional.of(top.color);
    }
    /** True while a native spell that must keep its own colors (blood school) is executing. */
    public static boolean suppressed() {
        Scope top = COLORS.get().peek();
        return top != null && top.color == null;
    }
    public static Scope push(ManaCastColor color) { return new Scope(Objects.requireNonNull(color, "color")); }
    public static Scope suppress() { return new Scope(null); }
    public static final class Scope implements AutoCloseable {
        private final ManaCastColor color;
        private final Thread thread = Thread.currentThread();
        private boolean closed;
        private Scope(ManaCastColor color) { this.color = color; COLORS.get().push(this); }
        @Override public void close() {
            if (closed) return;
            if (Thread.currentThread() != thread || COLORS.get().peek() != this)
                throw new IllegalStateException("Spell color contexts must close in stack order on their owning thread");
            COLORS.get().pop();
            if (COLORS.get().isEmpty()) COLORS.remove();
            closed = true;
        }
    }
    private SpellManaColorContext() { }
}
