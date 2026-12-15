package dev.arcanum.visualbridge.client;

import dev.arcanum.visualbridge.sustained.SustainedRecipe;
import dev.arcanum.visualbridge.network.SustainedChannelPayload;
import dev.arcanum.visualbridge.network.SustainedStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** A hold session can start only when the sustained spellbook's normal use method is reached. */
public final class SustainedInput {
    public static Consumer<SustainedStatePayload> STATE_CONSUMER = ignored -> {};
    private static final Map<Integer, TrackedState> STATES = new HashMap<>();
    private static boolean requested;
    private static boolean armed;
    private static InteractionHand armedHand = InteractionHand.MAIN_HAND;
    private static ResourceLocation armedDimension;
    private static boolean pendingStop;
    private static ResourceLocation pendingStopDimension;
    private static boolean blockedUntilRelease;
    private static int clientTicks;
    private static int lastKeepalive;

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(SustainedInput::tick);
    }

    /** Invoked by the client SpellBook.use mixin, never merely by detecting a held key. */
    public static void beginUse(InteractionHand hand) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.screen != null
                || minecraft.isPaused() || !minecraft.options.keyUse.isDown()
                || blockedUntilRelease || pendingStop || !minecraft.player.isAlive() || minecraft.player.isSpectator()
                || !SustainedRecipe.isSustainedBook(minecraft.player.getItemInHand(hand))) return;
        if (requested) {
            // A held input may not transfer a live session to another hand.
            if (armedHand != hand) endUse(true);
            return;
        }
        armed = true;
        armedHand = hand;
        armedDimension = minecraft.level.dimension().location();
        requested = true;
        lastKeepalive = clientTicks;
        PacketDistributor.sendToServer(new SustainedChannelPayload(true, hand));
    }

    private static void tick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        clientTicks++;
        if (minecraft.player == null || minecraft.level == null) {
            requested = false;
            armed = false;
            armedDimension = null;
            pendingStop = false;
            pendingStopDimension = null;
            blockedUntilRelease = false;
            STATES.clear();
            return;
        }
        if (pendingStop && !minecraft.level.dimension().location().equals(pendingStopDimension)) {
            // An acknowledgement from the departed world cannot arrive in this session.
            pendingStop = false;
            pendingStopDimension = null;
        }
        boolean keyDown = minecraft.options.keyUse.isDown();
        if (!keyDown) {
            boolean acknowledgeForcedStop = blockedUntilRelease;
            blockedUntilRelease = false;
            endUse(false);
            // A dimension change ends the server session, but the server still needs an
            // explicit release edge before it can accept a fresh hold from this player.
            if (acknowledgeForcedStop)
                PacketDistributor.sendToServer(new SustainedChannelPayload(false, armedHand));
        } else if (armed && (minecraft.screen != null || minecraft.isPaused()
                || !minecraft.player.isAlive() || minecraft.player.isSpectator()
                || !minecraft.level.dimension().location().equals(armedDimension)
                || !SustainedRecipe.isSustainedBook(minecraft.player.getItemInHand(armedHand)))) {
            boolean dimensionChanged = !minecraft.level.dimension().location().equals(armedDimension);
            // The authoritative dimension event stops the old server channel. Avoid sending
            // an immediate release here, which would clear the server's held-input latch.
            endUse(true, !dimensionChanged);
        } else if (armed && requested && !blockedUntilRelease && clientTicks - lastKeepalive >= 10) {
            lastKeepalive = clientTicks;
            PacketDistributor.sendToServer(new SustainedChannelPayload(true, armedHand));
        }
        STATES.entrySet().removeIf(entry -> clientTicks - entry.getValue().receivedTick > 35
                || !entry.getValue().payload.dimension().equals(minecraft.level.dimension().location()));
    }

    public static void receive(SustainedStatePayload payload) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.level.dimension().location().equals(payload.dimension())) return;
        if (!Float.isFinite(payload.radius()) || payload.radius() < 0 || payload.radius() > 20
                || !Double.isFinite(payload.x()) || !Double.isFinite(payload.y()) || !Double.isFinite(payload.z())) return;
        if (payload.active()) STATES.put(payload.ownerId(), new TrackedState(payload, clientTicks));
        else STATES.remove(payload.ownerId());
        if (minecraft.player != null && minecraft.player.getId() == payload.ownerId() && !payload.active()) {
            if (pendingStop && payload.dimension().equals(pendingStopDimension)) {
                // No new start is allowed before this acknowledgement; it belongs to our stop.
                pendingStop = false;
                pendingStopDimension = null;
            } else if (requested && minecraft.options.keyUse.isDown()) {
                // A denial or exhaustion stays stopped until normal Use is released.
                blockedUntilRelease = true;
            }
            requested = false;
            armed = false;
            armedDimension = null;
        }
        STATE_CONSUMER.accept(payload);
    }

    public static boolean isActive() {
        var player = Minecraft.getInstance().player;
        return player != null && isActive(player.getId());
    }
    public static boolean isActive(int playerId) { return STATES.containsKey(playerId); }
    public static SustainedStatePayload state(int playerId) {
        var state = STATES.get(playerId);
        return state == null ? null : state.payload;
    }

    private static void endUse(boolean blockUntilRelease) {
        endUse(blockUntilRelease, true);
    }
    private static void endUse(boolean blockUntilRelease, boolean sendStop) {
        if (requested) {
            if (sendStop) {
                pendingStop = true;
                pendingStopDimension = armedDimension;
                PacketDistributor.sendToServer(new SustainedChannelPayload(false, armedHand));
            } else {
                pendingStop = false;
                pendingStopDimension = null;
            }
        }
        requested = false;
        armed = false;
        armedDimension = null;
        if (blockUntilRelease) blockedUntilRelease = true;
    }
    private record TrackedState(SustainedStatePayload payload, int receivedTick) {}
    private SustainedInput() {}
}

