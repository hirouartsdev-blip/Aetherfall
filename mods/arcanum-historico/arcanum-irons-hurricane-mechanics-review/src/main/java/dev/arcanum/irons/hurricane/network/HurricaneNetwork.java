package dev.arcanum.irons.hurricane.network;

import dev.arcanum.irons.hurricane.HurricaneCastController;
import dev.arcanum.irons.hurricane.field.HurricaneFieldEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.function.Consumer;

/** Common-side facade. Dedicated servers never resolve client input or renderer classes. */
public final class HurricaneNetwork {
    public static Consumer<HurricaneChargeStatePayload> CLIENT_INPUT = ignored -> {};
    public static Consumer<HurricaneChargeStatePayload> CLIENT_CHARGE = ignored -> {};
    public static Consumer<HurricaneTargetPayload> CLIENT_TARGET = ignored -> {};
    private static long targetSequence;
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(HurricaneChargeActionPayload.TYPE, HurricaneChargeActionPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) HurricaneCastController.handle(player, payload);
                }));
        registrar.playToClient(HurricaneChargeStatePayload.TYPE, HurricaneChargeStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    CLIENT_INPUT.accept(payload);
                    CLIENT_CHARGE.accept(payload);
                }));
        registrar.playToClient(HurricaneTargetPayload.TYPE, HurricaneTargetPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_TARGET.accept(payload)));
    }
    public static void target(HurricaneFieldEntity field, Entity target, HurricaneTargetPayload.Phase phase) {
        if (field.level().isClientSide) return;
        PacketDistributor.sendToPlayersTrackingEntity(field, new HurricaneTargetPayload(field.getId(), field.getUUID(),
                target.getId(), target.getUUID(), field.level().dimension().location(), phase, ++targetSequence));
    }
    public static void targetToPlayer(HurricaneFieldEntity field, Entity target, HurricaneTargetPayload.Phase phase, ServerPlayer viewer) {
        if (field.level().isClientSide || viewer.level() != field.level()) return;
        PacketDistributor.sendToPlayer(viewer, new HurricaneTargetPayload(field.getId(), field.getUUID(),
                target.getId(), target.getUUID(), field.level().dimension().location(), phase, ++targetSequence));
    }
    private HurricaneNetwork() { }
}
