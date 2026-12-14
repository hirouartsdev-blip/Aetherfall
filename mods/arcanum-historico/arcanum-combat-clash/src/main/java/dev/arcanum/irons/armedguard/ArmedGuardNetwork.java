package dev.arcanum.irons.armedguard;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Optional channels keep older peers connected; only the server decides whether a hit was guarded. */
public final class ArmedGuardNetwork {
    public static Consumer<ArmedGuardStatePayload> CLIENT_STATE = ignored -> {};
    public static BooleanSupplier SERVER_SUPPORT = () -> false;
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("armed-guard-1").optional();
        registrar.playToServer(ArmedGuardHeldPayload.TYPE, ArmedGuardHeldPayload.STREAM_CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) ArmedGuardModule.held(player, payload.held());
            }));
        registrar.playToClient(ArmedGuardStatePayload.TYPE, ArmedGuardStatePayload.STREAM_CODEC,
            (payload, context) -> context.enqueueWork(() -> CLIENT_STATE.accept(payload)));
    }
    public static boolean hasServerSupport() { return SERVER_SUPPORT.getAsBoolean(); }
    public static void sendHeld(boolean held) {
        if (hasServerSupport()) PacketDistributor.sendToServer(new ArmedGuardHeldPayload(held));
    }
    static void send(ServerPlayer recipient, ArmedGuardStatePayload payload) {
        if (recipient.connection != null && NetworkRegistry.hasChannel(recipient.connection, ArmedGuardStatePayload.TYPE.id()))
            PacketDistributor.sendToPlayer(recipient, payload);
    }
    private ArmedGuardNetwork() {}
}
