package dev.arcanum.irons.staffs;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** Registro comum sem classe de cliente: o cliente pluga o próprio receptor em {@link #CLIENT_CAST}. */
@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
public final class StaffsNetwork {
    public static Consumer<StaffCastPayload> CLIENT_CAST = ignored -> {};

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(StaffCastPayload.TYPE, StaffCastPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_CAST.accept(payload)));
    }

    private StaffsNetwork() { }
}
