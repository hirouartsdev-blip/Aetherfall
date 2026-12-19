package dev.arcanum.irons.manacolor.visual;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.function.Consumer;

@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
public final class SpellManaVisualNetwork {
    public static Consumer<SpellManaVisualPayload> CLIENT_VISUAL = ignored -> { };
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(SpellManaVisualPayload.TYPE, SpellManaVisualPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_VISUAL.accept(payload)));
    }
    private SpellManaVisualNetwork() { }
}
