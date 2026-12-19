package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import net.minecraft.world.entity.LivingEntity;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.UUID;

/** Frozen server parameters around one native callback. Never reads a player's current book. */
public final class NativeTuningContext {
    public enum Phase { PREPARE, EFFECT, CHANNEL, COMPLETE, COOLDOWN }
    private static final ThreadLocal<Deque<Scope>> STACK = ThreadLocal.withInitial(ArrayDeque::new);

    public static double multiplier(String spellId, String key, LivingEntity caster) {
        return multiplierFor(spellId, key, caster == null ? null : caster.getUUID());
    }

    public static double multiplierFor(String spellId, String key, UUID casterId) {
        Scope scope = STACK.get().peek();
        if (scope == null || scope.snapshot == null || !scope.snapshot.spellId().toString().equals(spellId)
                || (casterId != null && !scope.snapshot.playerId().equals(casterId))) return 1.0;
        return scope.snapshot.parameters().getOrDefault(key, 1.0);
    }

    public static TuningCastSnapshot current() {
        Scope scope = STACK.get().peek();
        return scope == null ? null : scope.snapshot;
    }

    public static Scope open(TuningCastSnapshot snapshot) { return open(snapshot, Phase.EFFECT); }
    public static Scope open(TuningCastSnapshot snapshot, Phase phase) { return new Scope(Objects.requireNonNull(snapshot), phase); }
    public static Phase phase() { Scope scope = STACK.get().peek(); return scope == null ? null : scope.phase; }
    public static boolean claimCallback(Phase phase) {
        Scope scope = STACK.get().peek();
        if (scope == null || scope.snapshot == null || scope.phase != phase || scope.callbackClaimed) return false;
        scope.callbackClaimed = true; return true;
    }
    /** An unrelated direct/native callback cannot borrow casterless getters from its caller. */
    public static Scope isolate(String spellId, LivingEntity caster, boolean bookSource) {
        var current = current();
        return current != null && (!bookSource || !current.spellId().toString().equals(spellId)
                || caster == null || !current.playerId().equals(caster.getUUID())) ? new Scope(null, null) : null;
    }

    public static final class Scope implements AutoCloseable {
        private final TuningCastSnapshot snapshot;
        private final Phase phase;
        private final Thread owner = Thread.currentThread();
        private boolean closed, callbackClaimed;
        private Scope(TuningCastSnapshot snapshot, Phase phase) { this.snapshot = snapshot; this.phase = phase; STACK.get().push(this); }
        @Override public void close() {
            if (closed) return;
            if (owner != Thread.currentThread() || STACK.get().peek() != this)
                throw new IllegalStateException("Native tuning scopes must close in order on their server thread");
            STACK.get().pop();
            if (STACK.get().isEmpty()) STACK.remove();
            closed = true;
        }
    }
    private NativeTuningContext() { }
}
