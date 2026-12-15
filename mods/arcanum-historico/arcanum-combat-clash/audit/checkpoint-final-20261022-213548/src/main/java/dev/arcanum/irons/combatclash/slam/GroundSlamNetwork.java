package dev.arcanum.irons.combatclash.slam;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

public final class GroundSlamNetwork {
    public static Consumer<GroundSlamStatePayload> CLIENT_STATE = ignored -> {};
    public static Consumer<GroundSlamImpactPayload> CLIENT_IMPACT = ignored -> {};
    public static BooleanSupplier SERVER_SUPPORT = () -> false;
    public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("ground-slam-3").optional();
        r.playToServer(GroundSlamChargePayload.TYPE, GroundSlamChargePayload.STREAM_CODEC,
                (p, c) -> c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer player) GroundSlamModule.charge(player, p); }));
        r.playToServer(GroundSlamRequestPayload.TYPE, GroundSlamRequestPayload.STREAM_CODEC,
                (p, c) -> c.enqueueWork(() -> { if (c.player() instanceof ServerPlayer player) GroundSlamModule.request(player); }));
        r.playToClient(GroundSlamStatePayload.TYPE, GroundSlamStatePayload.STREAM_CODEC,
                (p, c) -> c.enqueueWork(() -> CLIENT_STATE.accept(p)));
        r.playToClient(GroundSlamImpactPayload.TYPE, GroundSlamImpactPayload.STREAM_CODEC,
                (p, c) -> c.enqueueWork(() -> CLIENT_IMPACT.accept(p)));
    }
    public static void request() { if (SERVER_SUPPORT.getAsBoolean()) PacketDistributor.sendToServer(new GroundSlamRequestPayload()); }
    public static void charge(int action, int forward, int strafe) {
        if (SERVER_SUPPORT.getAsBoolean()) PacketDistributor.sendToServer(new GroundSlamChargePayload((byte) action, (byte) forward, (byte) strafe));
    }
    static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && NetworkRegistry.hasChannel(player.connection, payload.type().id()))
            PacketDistributor.sendToPlayer(player, payload);
    }
    static void broadcast(ServerPlayer owner, CustomPacketPayload payload) {
        send(owner, payload);
        for (ServerPlayer observer : owner.serverLevel().getChunkSource().chunkMap.getPlayers(owner.chunkPosition(), false))
            if (observer != owner) send(observer, payload);
    }
    private GroundSlamNetwork() {}
}
