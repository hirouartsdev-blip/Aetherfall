package dev.arcanum.irons.nativefireball;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Book parameters only. This bridge never debits mana, computes a price or dispatches a spell. */
@EventBusSubscriber(modid = "arcanum")
public final class NativeFireballBridge {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fireball");
    private static final Set<UUID> REJECTED = new HashSet<>();
    private static final Set<UUID> COMMITTING = new HashSet<>();
    private static final ThreadLocal<Deque<TuningCastSnapshot>> EFFECTS = ThreadLocal.withInitial(ArrayDeque::new);

    public static TuningCastSnapshot prepared(ServerPlayer player) {
        var snapshot = TuningService.currentCast(player);
        return snapshot != null && ID.equals(snapshot.spellId()) ? snapshot : null;
    }

    /** Available only inside the original post-debit onCast invocation, never its earlier event. */
    public static TuningCastSnapshot effectFor(LivingEntity caster) {
        TuningCastSnapshot snapshot = EFFECTS.get().peek();
        return snapshot != null && snapshot.playerId().equals(caster.getUUID()) && ID.equals(snapshot.spellId()) ? snapshot : null;
    }

    public static Scope openEffect(ServerPlayer caster) {
        var snapshot = prepared(caster);
        return snapshot == null ? null : new Scope(snapshot);
    }

    public static void reject(ServerPlayer caster) { REJECTED.add(caster.getUUID()); }
    public static boolean beginCommit(ServerPlayer caster) { return COMMITTING.add(caster.getUUID()); }
    public static void endCommit(ServerPlayer caster) { COMMITTING.remove(caster.getUUID()); }
    public static boolean consumeRejection(ServerPlayer caster) { return REJECTED.remove(caster.getUUID()); }
    public static void clear(ServerPlayer caster, TuningCastSnapshot snapshot) {
        if (snapshot != null) TuningService.clearCast(caster, snapshot);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        REJECTED.remove(event.getEntity().getUUID());
        COMMITTING.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { REJECTED.clear(); COMMITTING.clear(); EFFECTS.remove(); }

    public static final class Scope implements AutoCloseable {
        private final TuningCastSnapshot snapshot;
        private final Thread thread = Thread.currentThread();
        private boolean closed;
        private Scope(TuningCastSnapshot snapshot) { this.snapshot = snapshot; EFFECTS.get().push(snapshot); }
        @Override public void close() {
            if (closed) return;
            if (Thread.currentThread() != thread || EFFECTS.get().peek() != snapshot)
                throw new IllegalStateException("Native Fireball scopes must close in stack order on their server thread");
            EFFECTS.get().pop();
            if (EFFECTS.get().isEmpty()) EFFECTS.remove();
            closed = true;
        }
    }
    private NativeFireballBridge() { }
}
