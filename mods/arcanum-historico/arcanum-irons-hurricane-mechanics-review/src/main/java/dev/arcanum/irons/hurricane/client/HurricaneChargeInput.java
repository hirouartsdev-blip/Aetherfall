package dev.arcanum.irons.hurricane.client;

import dev.arcanum.irons.hurricane.network.HurricaneChargeActionPayload;
import dev.arcanum.irons.hurricane.network.HurricaneChargeActionPayload.Action;
import dev.arcanum.irons.hurricane.network.HurricaneChargeStatePayload;
import dev.arcanum.irons.hurricane.network.HurricaneChargeStatePayload.Phase;
import dev.arcanum.irons.hurricane.network.HurricaneNetwork;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import io.redspace.ironsspellbooks.player.ClientSpellCastHelper;
import io.redspace.ironsspellbooks.player.KeyMappings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** Observes existing Iron bindings; native input remains responsible for starting a cast. */
public final class HurricaneChargeInput {
    private static final int HOLD_INTERVAL_TICKS = 10;
    private static boolean registered;
    private static long lastSequence = -1;
    private static UUID lastCastId;
    private static boolean lastCastTerminal;
    private static Session session;

    public static void register() {
        if (registered) return;
        registered = true;
        HurricaneNetwork.CLIENT_INPUT = HurricaneChargeInput::receive;
        NeoForge.EVENT_BUS.addListener(HurricaneChargeInput::tick);
        NeoForge.EVENT_BUS.addListener(HurricaneChargeInput::login);
        NeoForge.EVENT_BUS.addListener(HurricaneChargeInput::logout);
    }

    private static void receive(HurricaneChargeStatePayload state) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null
                || !minecraft.player.getUUID().equals(state.playerUUID())
                || state.sequence() <= lastSequence) return;
        lastSequence = state.sequence();

        if (state.phase() == Phase.RELEASED || state.phase() == Phase.CANCELLED) {
            if (session != null && session.castId.equals(state.castId())) session = null;
            lastCastId = state.castId();
            lastCastTerminal = true;
            return;
        }
        // An old PREPARING/READY cannot revive a cast after its terminal acknowledgement.
        if (state.castId().equals(lastCastId) && lastCastTerminal) return;
        if (session != null && session.castId.equals(state.castId())) return;
        // READY is an update of a known charge, never permission to invent a new input session.
        if (state.phase() != Phase.PREPARING) return;

        if (session != null) terminate(session, Action.CANCEL);
        lastCastId = state.castId();
        lastCastTerminal = false;
        KeyMapping held = heldBinding(minecraft);
        session = new Session(state.castId(), state.dimension(), state.spellId(), state.playerId(), held);
        if (held == null || !canHold(minecraft, session)) {
            // A release before this acknowledgement has no authenticated input edge to launch.
            terminate(session, Action.CANCEL);
            return;
        }
        // Only BOOK has this session: keep the original instant SCROLL path untouched.
        if (held == minecraft.options.keyUse) ClientSpellCastHelper.setSuppressRightClicks(true);
        send(session, Action.HOLD);
    }

    private static KeyMapping heldBinding(Minecraft minecraft) {
        if (KeyMappings.SPELLBOOK_CAST_ACTIVE_KEYMAP.isDown())
            return KeyMappings.SPELLBOOK_CAST_ACTIVE_KEYMAP;
        for (KeyMapping quickCast : KeyMappings.QUICK_CAST_MAPPINGS)
            if (quickCast.isDown()) return quickCast;
        return minecraft.options.keyUse.isDown() ? minecraft.options.keyUse : null;
    }

    private static void tick(ClientTickEvent.Post event) {
        Session active = session;
        if (active == null || active.terminalSent) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!canHold(minecraft, active)) {
            terminate(active, Action.CANCEL);
            return;
        }
        // Native start packets can follow PREPARING; only observe disappearance after seeing start.
        if (ClientMagicData.isCasting()) {
            if (!active.spellId.toString().equals(ClientMagicData.getCastingSpellId())) {
                terminate(active, Action.CANCEL);
                return;
            }
            active.nativeCastObserved = true;
        } else if (active.nativeCastObserved) {
            terminate(active, Action.CANCEL);
            return;
        }
        if (!active.binding.isDown()) {
            terminate(active, Action.RELEASE);
            return;
        }
        if (++active.ticksSinceHold >= HOLD_INTERVAL_TICKS) {
            active.ticksSinceHold = 0;
            send(active, Action.HOLD);
        }
    }

    private static boolean canHold(Minecraft minecraft, Session active) {
        return minecraft.player != null && minecraft.level != null && minecraft.getConnection() != null
                && minecraft.player.getId() == active.playerId && minecraft.player.isAlive()
                && !minecraft.player.isSpectator() && minecraft.screen == null && minecraft.isWindowActive()
                && minecraft.level.dimension().location().equals(active.dimension);
    }

    private static void terminate(Session active, Action action) {
        if (active.terminalSent) return;
        active.terminalSent = true;
        send(active, action);
    }

    private static void send(Session active, Action action) {
        if (Minecraft.getInstance().getConnection() != null)
            PacketDistributor.sendToServer(new HurricaneChargeActionPayload(active.castId, active.dimension, action));
    }

    private static void login(ClientPlayerNetworkEvent.LoggingIn event) { clear(); }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    private static void clear() {
        session = null;
        lastSequence = -1;
        lastCastId = null;
        lastCastTerminal = false;
    }

    private static final class Session {
        final UUID castId;
        final ResourceLocation dimension;
        final ResourceLocation spellId;
        final int playerId;
        final KeyMapping binding;
        int ticksSinceHold;
        boolean nativeCastObserved;
        boolean terminalSent;

        Session(UUID castId, ResourceLocation dimension, ResourceLocation spellId, int playerId,
                KeyMapping binding) {
            this.castId = castId;
            this.dimension = dimension;
            this.spellId = spellId;
            this.playerId = playerId;
            this.binding = binding;
        }
    }

    private HurricaneChargeInput() { }
}
