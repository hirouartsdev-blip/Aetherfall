package dev.arcanum.visualbridge.client;

import dev.arcanum.visualbridge.common.WindRecipe;
import dev.arcanum.visualbridge.network.WindChannelPayload;
import dev.arcanum.visualbridge.network.WindStatePayload;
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

/** A hold session can start only when the wind spellbook's normal use method is reached. */
public final class WindChannelInput {
    public static Consumer<WindStatePayload> STATE_CONSUMER = ignored -> {};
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
        NeoForge.EVENT_BUS.addListener(WindChannelInput::tick);
    }

    /** Invoked by the client SpellBook.use mixin, never merely by detecting a held key. */
    public static void beginUse(InteractionHand hand) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.screen != null
                || minecraft.isPaused() || !minecraft.options.keyUse.isDown()
                || blockedUntilRelease || pendingStop || !minecraft.player.isAlive() || minecraft.player.isSpectator()
                || !WindRecipe.isWindBook(minecraft.player.getItemInHand(hand))) return;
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
        PacketDistributor.sendToServer(new WindChannelPayload(true, hand));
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
            blockedUntilRelease = false;
            endUse(false);
        } else if (armed && (minecraft.screen != null || minecraft.isPaused()
                || !minecraft.player.isAlive() || minecraft.player.isSpectator()
                || !minecraft.level.dimension().location().equals(armedDimension)
                || !WindRecipe.isWindBook(minecraft.player.getItemInHand(armedHand)))) {
            endUse(true);
        } else if (armed && requested && !blockedUntilRelease && clientTicks - lastKeepalive >= 10) {
            lastKeepalive = clientTicks;
            PacketDistributor.sendToServer(new WindChannelPayload(true, armedHand));
        }
        STATES.entrySet().removeIf(entry -> clientTicks - entry.getValue().receivedTick > 35
                || !entry.getValue().payload.dimension().equals(minecraft.level.dimension().location()));
    }

    public static void receive(WindStatePayload payload) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.level.dimension().location().equals(payload.dimension())) return;
        if (!Float.isFinite(payload.strength()) || !Float.isFinite(payload.reach())
                || !Float.isFinite(payload.aperture())) return;
        if (payload.active()) STATES.put(payload.playerId(), new TrackedState(payload, clientTicks));
        else STATES.remove(payload.playerId());
        if (minecraft.player != null && minecraft.player.getId() == payload.playerId() && !payload.active()) {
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
    public static WindStatePayload state(int playerId) {
        var state = STATES.get(playerId);
        return state == null ? null : state.payload;
    }

    private static void endUse(boolean blockUntilRelease) {
        if (requested) {
            pendingStop = true;
            pendingStopDimension = armedDimension;
            PacketDistributor.sendToServer(new WindChannelPayload(false, armedHand));
        }
        requested = false;
        armed = false;
        armedDimension = null;
        if (blockUntilRelease) blockedUntilRelease = true;
    }
    private record TrackedState(WindStatePayload payload, int receivedTick) {}
    private WindChannelInput() {}
}
