package dev.arcanum.irons.manacolor.spell.buff;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
public final class SpellBuffColorNetwork {
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(SpellBuffColorPayload.TYPE, SpellBuffColorPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> payload.apply(context.player().level())));
    }
    @EventBusSubscriber(modid = "arcanum")
    public static final class Tracking {
        @SubscribeEvent public static void tracked(PlayerEvent.StartTracking event) {
            if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof LivingEntity target) {
                var colors = SpellBuffColors.snapshots(target);
                if (!colors.isEmpty()) PacketDistributor.sendToPlayer(viewer, SpellBuffColorPayload.of(target, colors));
            }
        }
    }
    private SpellBuffColorNetwork() { }
}
