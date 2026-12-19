package dev.arcanum.irons.manacolor;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** Common registration contains no client class reference; payload is server-to-client only. */
@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
public final class ManaFireballParticleNetwork {
    public static Consumer<ManaFireballImpactPayload> CLIENT_IMPACT = ignored -> {};
    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(ManaFireballImpactPayload.TYPE, ManaFireballImpactPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_IMPACT.accept(payload)));
    }
    private ManaFireballParticleNetwork() {}
}
