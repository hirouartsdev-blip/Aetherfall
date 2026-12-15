package dev.aetherfall.impact;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.function.BiConsumer;

/** This common facade contains no client classes and never registers a server-bound meter packet. */
public final class ImpactNetwork {
    public static BiConsumer<ImpactStatePayload, IPayloadContext> CLIENT_STATE = (payload, context) -> {};

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(ImpactStatePayload.TYPE,
                ImpactStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_STATE.accept(payload, context)));
    }

    public static void send(ServerPlayer player, int percent, boolean ragdolled) {
        // Existing clients keep the server mechanics without being disconnected for a missing HUD addon.
        if (player.connection == null || !NetworkRegistry.hasChannel(player.connection, ImpactStatePayload.TYPE.id())) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new ImpactStatePayload(player.getUUID(), player.getId(),
                player.level().dimension().location(), Math.clamp(percent, 0, 100), ragdolled));
    }

    private ImpactNetwork() {}
}
