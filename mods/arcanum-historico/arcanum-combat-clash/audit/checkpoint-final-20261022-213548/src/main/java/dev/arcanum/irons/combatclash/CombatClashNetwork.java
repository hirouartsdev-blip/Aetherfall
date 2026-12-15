package dev.arcanum.irons.combatclash;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

public final class CombatClashNetwork {
    public static Consumer<CombatClashStatePayload> CLIENT_STATE = ignored -> {};
    public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("combat-clash-1").optional();
        r.playToServer(CombatClashPulsePayload.TYPE, CombatClashPulsePayload.STREAM_CODEC,
            (p,c) -> c.enqueueWork(() -> {
                if (c.player() instanceof ServerPlayer player && p.sequence() > 0 && p.sequence() < 10000)
                    CombatClashModule.pulse(player, p.sessionId(), p.sequence());
            }));
        r.playToClient(CombatClashStatePayload.TYPE, CombatClashStatePayload.STREAM_CODEC,
            (p,c) -> c.enqueueWork(() -> CLIENT_STATE.accept(p)));
    }
    public static boolean hasSupport(ServerPlayer player) {
        return player.connection != null && NetworkRegistry.hasChannel(player.connection, CombatClashStatePayload.TYPE.id())
            && NetworkRegistry.hasChannel(player.connection, CombatClashPulsePayload.TYPE.id());
    }
    public static void send(ServerPlayer player, CombatClashStatePayload state) {
        if (hasSupport(player)) PacketDistributor.sendToPlayer(player, state);
    }
    public static void broadcast(LivingEntity anchor, CombatClashStatePayload state) {
        if (!(anchor.level() instanceof ServerLevel level)) return;
        for (ServerPlayer player : level.players())
            if (player.getUUID().equals(state.first()) || player.getUUID().equals(state.second()) || player.distanceToSqr(anchor) <= 96 * 96)
                send(player, state);
    }
    private CombatClashNetwork() {}
}
