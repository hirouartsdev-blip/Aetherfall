package dev.arcanum.irons.manacolor.particles;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.function.Consumer;

@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
public final class SpellManaParticleNetwork {
    public static Consumer<SpellManaParticlePayload> CLIENT_PARTICLES = ignored -> {};
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(SpellManaParticlePayload.TYPE, SpellManaParticlePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_PARTICLES.accept(payload)));
    }
    private SpellManaParticleNetwork() { }
}
