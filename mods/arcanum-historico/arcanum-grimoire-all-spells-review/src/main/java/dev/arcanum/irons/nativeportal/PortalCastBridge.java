package dev.arcanum.irons.nativeportal;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningCatalog;
import dev.arcanum.irons.tuning.TuningService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayDeque;
import java.util.Deque;

/** Narrow first-placement context; the pair owns the frozen size for every later recast. */
public final class PortalCastBridge {
    private static final ThreadLocal<Deque<TuningCastSnapshot>> EFFECTS = ThreadLocal.withInitial(ArrayDeque::new);

    public static TuningCastSnapshot prepared(ServerPlayer player) {
        TuningCastSnapshot snapshot = TuningService.currentCast(player);
        return snapshot != null && TuningCatalog.NATIVE_PORTAL_ID.equals(snapshot.spellId()) ? snapshot : null;
    }
    public static TuningCastSnapshot effectFor(Player owner) {
        TuningCastSnapshot snapshot = EFFECTS.get().peek();
        return snapshot != null && snapshot.playerId().equals(owner.getUUID()) ? snapshot : null;
    }
    public static Scope open(TuningCastSnapshot snapshot) { return new Scope(snapshot); }
    public static final class Scope implements AutoCloseable {
        private final TuningCastSnapshot snapshot;
        private boolean closed;
        private Scope(TuningCastSnapshot snapshot) { this.snapshot = snapshot; EFFECTS.get().push(snapshot); }
        @Override public void close() {
            if (closed) return;
            if (EFFECTS.get().peek() != snapshot) throw new IllegalStateException("Portal scopes must close in stack order");
            EFFECTS.get().pop();
            if (EFFECTS.get().isEmpty()) EFFECTS.remove();
            closed = true;
        }
    }
    private PortalCastBridge() { }
}
