package dev.arcanum.irons.hurricane;

import dev.arcanum.irons.hurricane.field.HurricaneFieldEntity;
import dev.arcanum.irons.hurricane.network.HurricaneChargeActionPayload;
import dev.arcanum.irons.hurricane.network.HurricaneChargeStatePayload;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One server-owned charge. Only a matching explicit RELEASE can enter its payment phase. */
public final class HurricaneCastController {
    private static final Map<UUID, State> CASTS = new HashMap<>();
    private static final Map<UUID, Long> SEQUENCES = new HashMap<>();

    public static void begin(ServerPlayer player, TuningCastSnapshot snapshot, String slot) {
        if (!snapshot.playerId().equals(player.getUUID()) || !isHurricane(snapshot.spellId())
                || CASTS.containsKey(player.getUUID())) throw new IllegalArgumentException("Invalid hurricane session");
        CASTS.put(player.getUUID(), new State(player, snapshot, slot));
    }
    /** Called after Iron installs its native casting state and start packets. */
    public static void started(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        if (state == null) return;
        state.started = true;
        state.castingItem = MagicData.getPlayerMagicData(player).getPlayerCastingItem();
        send(player, state, HurricaneChargeStatePayload.Phase.PREPARING);
    }
    public static TuningCastSnapshot snapshot(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        return state == null ? null : state.snapshot;
    }
    /** Timer guard applies only to this player's exact server MagicData and current snapshot. */
    public static boolean isCharging(ServerPlayer player, MagicData magic) {
        State state = CASTS.get(player.getUUID());
        return state != null && state.started && magic == MagicData.getPlayerMagicData(player)
                && state.clock.isCharging(now(player)) && nativeState(player, state, magic)
                && state.snapshot.equals(TuningService.currentCast(player));
    }
    public static void tick(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        if (state == null || state.clock.phase() != HurricaneChargeSession.Phase.CHARGING) return;
        if (!isCharging(player, MagicData.getPlayerMagicData(player)) || !contextValid(player, state)
                || !TuningService.validateCharging(player, state.snapshot)) { cancel(player); return; }
        long now = now(player);
        var phase = state.clock.ready(now) ? HurricaneChargeStatePayload.Phase.READY : HurricaneChargeStatePayload.Phase.PREPARING;
        if (now - state.lastSent >= 5 || phase != state.lastPhase) send(player, state, phase);
    }
    public static void handle(ServerPlayer player, HurricaneChargeActionPayload action) {
        State state = CASTS.get(player.getUUID());
        // Old/reentrant actions cannot cancel, refresh or charge another/committing session.
        if (state == null || !state.snapshot.castId().equals(action.castId())
                || !state.level.dimension().location().equals(action.dimension())
                || state.clock.phase() != HurricaneChargeSession.Phase.CHARGING) return;
        if (action.action() == HurricaneChargeActionPayload.Action.CANCEL) { cancel(player); return; }
        if (!isCharging(player, MagicData.getPlayerMagicData(player)) || !contextValid(player, state)
                || !TuningService.validateCharging(player, state.snapshot)) { cancel(player); return; }
        if (action.action() == HurricaneChargeActionPayload.Action.HOLD) {
            if (!state.clock.hold(now(player))) cancel(player);
            return;
        }
        if (!state.clock.release(now(player))) { cancel(player); return; }
        state.releaseAim = player.getLookAngle();
        state.releasePosition = player.position();
        var spell = SpellRegistry.getSpell(state.snapshot.spellId().toString());
        if (!(spell instanceof HurricaneSpell hurricane)) { cancel(player); return; }
        try {
            hurricane.castSpell(player.level(), state.snapshot.level(), player, CastSource.SPELLBOOK, true);
        } finally {
            // This explicit release owns native completion; a held timer never reaches it.
            try {
                if (CASTS.get(player.getUUID()) == state)
                    hurricane.onServerCastComplete(player.level(), state.snapshot.level(), player,
                            MagicData.getPlayerMagicData(player), !state.success);
            } finally {
                if (CASTS.get(player.getUUID()) == state) {
                    TuningService.clearCast(player, state.snapshot);
                    end(player);
                }
            }
        }
    }
    public static boolean beginCommit(ServerPlayer player, ResourceLocation spellId) {
        State state = CASTS.get(player.getUUID());
        if (state == null || !state.snapshot.spellId().equals(spellId) || state.commitEntered
                || !releaseStillValid(player, state.snapshot)) return false;
        state.commitEntered = true;
        return true;
    }
    /** No balance check: the backend also calls this after the single quoted payment. */
    public static boolean releaseStillValid(ServerPlayer player, TuningCastSnapshot snapshot) {
        State state = CASTS.get(player.getUUID());
        return state != null && state.snapshot.equals(snapshot) && state.clock.committing(now(player))
                && !state.rejected && nativeState(player, state, MagicData.getPlayerMagicData(player))
                && contextValid(player, state) && state.releaseAim != null && state.releasePosition != null
                && state.releaseAim.distanceToSqr(player.getLookAngle()) < 1.0e-8
                && state.releasePosition.distanceToSqr(player.position()) < 1.0e-8
                && HurricaneFieldEntity.canLaunch(player.serverLevel(), player);
    }
    public static TuningCastSnapshot consumeEffect(ServerPlayer player, ResourceLocation spellId) {
        State state = CASTS.get(player.getUUID());
        if (state == null || !state.snapshot.spellId().equals(spellId) || !state.commitEntered
                || state.effectConsumed || !releaseStillValid(player, state.snapshot)) return null;
        state.effectConsumed = true;
        return state.snapshot;
    }
    public static void spawned(ServerPlayer player, HurricaneFieldEntity field) {
        State state = CASTS.get(player.getUUID());
        if (state != null && state.effectConsumed) state.fieldId = field.getId();
    }
    public static void committed(ServerPlayer player, boolean accepted) {
        State state = CASTS.get(player.getUUID());
        if (state != null) state.success = accepted && state.effectConsumed && state.fieldId >= 0 && !state.rejected;
    }
    public static void reject(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        if (state != null) state.rejected = true;
    }
    public static boolean wasRejected(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        return state != null && (state.rejected || !state.success);
    }
    public static void end(ServerPlayer player) {
        State state = CASTS.remove(player.getUUID());
        if (state == null) return;
        if (state.success) state.clock.finish(); else state.clock.cancel();
        if (state.started) send(player, state, state.success
                ? HurricaneChargeStatePayload.Phase.RELEASED : HurricaneChargeStatePayload.Phase.CANCELLED);
    }
    private static void cancel(ServerPlayer player) {
        State state = CASTS.get(player.getUUID());
        if (state == null) return;
        state.rejected = true;
        state.clock.cancel();
        MagicData magic = MagicData.getPlayerMagicData(player);
        if (magic.isCasting() && state.snapshot.spellId().toString().equals(magic.getCastingSpellId())) {
            SpellRegistry.getSpell(magic.getCastingSpellId()).onServerCastComplete(player.level(), state.snapshot.level(), player, magic, true);
        } else {
            TuningService.clearCast(player, state.snapshot);
            end(player);
        }
    }
    private static boolean nativeState(ServerPlayer player, State state, MagicData magic) {
        return state.level == player.level() && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && magic.isCasting() && magic.getCastSource() == CastSource.SPELLBOOK
                && state.snapshot.spellId().toString().equals(magic.getCastingSpellId())
                && state.snapshot.level() == magic.getCastingSpellLevel()
                && state.slot.equals(magic.getCastingEquipmentSlot());
    }
    private static boolean contextValid(ServerPlayer player, State state) {
        if (!state.selection.equals(selection(player))) return false;
        if (SpellSelectionManager.MAINHAND.equals(state.slot) && player.getMainHandItem() != state.castingItem) return false;
        if (SpellSelectionManager.OFFHAND.equals(state.slot) && player.getOffhandItem() != state.castingItem) return false;
        return true;
    }
    private static String selection(ServerPlayer player) {
        var selected = new SpellSelectionManager(player).getSelection();
        return selected == null ? "" : selected.slot + ":" + selected.slotIndex + ":"
                + selected.spellData.getSpell().getSpellId() + ":" + selected.spellData.getLevel();
    }
    private static void send(ServerPlayer player, State state, HurricaneChargeStatePayload.Phase phase) {
        state.lastSent = now(player);
        state.lastPhase = phase;
        long sequence = SEQUENCES.merge(player.getUUID(), 1L, Long::sum);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new HurricaneChargeStatePayload(
                state.snapshot.castId(), player.getUUID(), player.getId(), state.level.dimension().location(),
                state.snapshot.spellId(), phase, sequence, state.clock.elapsed(now(player)), state.clock.required(), state.fieldId));
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
        SEQUENCES.remove(event.getEntity().getUUID());
    }
    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { CASTS.clear(); SEQUENCES.clear(); }
    private static long now(ServerPlayer player) { return player.serverLevel().getGameTime(); }
    public static boolean isHurricane(ResourceLocation id) {
        return HurricaneSpell.HURRICANE_ID.equals(id) || HurricaneSpell.FIRE_HURRICANE_ID.equals(id);
    }
    private static final class State {
        final TuningCastSnapshot snapshot;
        final ServerLevel level;
        final String slot, selection;
        final HurricaneChargeSession clock;
        ItemStack castingItem = ItemStack.EMPTY;
        Vec3 releaseAim, releasePosition;
        long lastSent;
        HurricaneChargeStatePayload.Phase lastPhase;
        int fieldId = -1;
        boolean started, commitEntered, effectConsumed, success, rejected;
        State(ServerPlayer player, TuningCastSnapshot snapshot, String slot) {
            this.snapshot = snapshot;
            this.level = player.serverLevel();
            this.slot = slot;
            this.selection = selection(player);
            this.clock = new HurricaneChargeSession(now(player), HurricaneChargeConfig.REQUIRED_TICKS.get(),
                    HurricaneChargeConfig.TIMEOUT_TICKS.get(), HurricaneChargeConfig.KEEPALIVE_TICKS.get());
        }
    }
    private HurricaneCastController() { }
}
