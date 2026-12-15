package dev.arcanum.irons.spells;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Cast-local immutable tuning, never a second mana account or persistent book state. */
public final class FireballCastController {
    private static final Map<UUID, State> CASTS = new HashMap<>();
    private static final Set<UUID> REJECTED = new HashSet<>();

    public static void begin(ServerPlayer player, TuningCastSnapshot snapshot) {
        if (!snapshot.playerId().equals(player.getUUID()) || !snapshot.spellId().equals(ArcanumSpellRegistry.FIREBALL_ID))
            throw new IllegalArgumentException("Snapshot does not belong to this caster and Fireball");
        REJECTED.remove(player.getUUID());
        CASTS.put(player.getUUID(), new State(snapshot));
    }

    public static TuningCastSnapshot snapshot(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        return state == null ? null : state.snapshot;
    }

    /** The native paid completion may create one effect; repeated calls cannot replay its projectile. */
    public static TuningCastSnapshot consumeEffect(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        if (state == null || !state.committing || state.effectConsumed) return null;
        state.effectConsumed = true;
        return state.snapshot;
    }

    public static boolean beginCommit(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        if (state == null || state.committing || state.effectConsumed) return false;
        state.committing = true;
        return true;
    }

    public static void end(ServerPlayer player) {
        CASTS.remove(player.getUUID());
        REJECTED.remove(player.getUUID());
    }

    public static void reject(ServerPlayer player) {
        REJECTED.add(player.getUUID());
    }

    public static boolean wasRejected(ServerPlayer player) {
        return REJECTED.contains(player.getUUID());
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        CASTS.remove(event.getEntity().getUUID());
        REJECTED.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { CASTS.clear(); REJECTED.clear(); }

    private static final class State {
        final TuningCastSnapshot snapshot;
        boolean committing, effectConsumed;
        State(TuningCastSnapshot snapshot) { this.snapshot = snapshot; }
    }
    private FireballCastController() { }
}
