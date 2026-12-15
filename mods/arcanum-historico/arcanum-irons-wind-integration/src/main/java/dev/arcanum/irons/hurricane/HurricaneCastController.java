package dev.arcanum.irons.hurricane;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Holds one immutable hurricane cast until its native completion or cancellation. */
public final class HurricaneCastController {
    private static final Map<UUID, State> CASTS = new HashMap<>();
    private static final Set<UUID> REJECTED = new HashSet<>();

    public static void begin(ServerPlayer player, TuningCastSnapshot snapshot) {
        if (!snapshot.playerId().equals(player.getUUID()) || !isHurricane(snapshot.spellId()))
            throw new IllegalArgumentException("Snapshot does not belong to this caster and hurricane spell");
        REJECTED.remove(player.getUUID());
        CASTS.put(player.getUUID(), new State(snapshot));
    }

    public static TuningCastSnapshot snapshot(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        return state == null ? null : state.snapshot;
    }

    public static boolean beginCommit(ServerPlayer player, ResourceLocation spellId) {
        State state = CASTS.get(player.getUUID());
        if (state == null || !state.snapshot.spellId().equals(spellId)
                || state.committing || state.effectConsumed) return false;
        state.committing = true;
        return true;
    }

    /** An accepted native payment may create one field; repeated callbacks cannot replay it. */
    public static TuningCastSnapshot consumeEffect(ServerPlayer player, ResourceLocation spellId) {
        State state = CASTS.get(player.getUUID());
        if (state == null || !state.snapshot.spellId().equals(spellId)
                || !state.committing || state.effectConsumed) return null;
        state.effectConsumed = true;
        return state.snapshot;
    }

    public static void reject(ServerPlayer player) { REJECTED.add(player.getUUID()); }
    public static boolean wasRejected(ServerPlayer player) { return REJECTED.contains(player.getUUID()); }

    public static void end(ServerPlayer player) {
        CASTS.remove(player.getUUID());
        REJECTED.remove(player.getUUID());
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        CASTS.remove(event.getEntity().getUUID());
        REJECTED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        CASTS.clear();
        REJECTED.clear();
    }

    private static boolean isHurricane(ResourceLocation id) {
        return HurricaneSpell.HURRICANE_ID.equals(id) || HurricaneSpell.FIRE_HURRICANE_ID.equals(id);
    }

    private static final class State {
        final TuningCastSnapshot snapshot;
        boolean committing, effectConsumed;
        State(TuningCastSnapshot snapshot) { this.snapshot = snapshot; }
    }

    private HurricaneCastController() { }
}
