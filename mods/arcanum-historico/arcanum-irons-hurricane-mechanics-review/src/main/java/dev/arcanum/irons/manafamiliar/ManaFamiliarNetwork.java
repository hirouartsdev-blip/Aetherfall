package dev.arcanum.irons.manafamiliar;

import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** Network boundary for server-authoritative familiar state and input. */
public final class ManaFamiliarNetwork {
    public static Consumer<ManaFamiliarProfilePayload> CLIENT_PROFILE = ignored -> {};

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(ManaFamiliarActionPayload.TYPE, ManaFamiliarActionPayload.STREAM_CODEC,
                (payload, context) -> ManaFamiliarController.handle(payload, context));
        registrar.playToClient(ManaFamiliarProfilePayload.TYPE, ManaFamiliarProfilePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_PROFILE.accept(payload)));
    }

    public static void toggle() {
        PacketDistributor.sendToServer(new ManaFamiliarActionPayload(ManaFamiliarActionPayload.TOGGLE));
    }

    public static void reveal() {
        PacketDistributor.sendToServer(new ManaFamiliarActionPayload(ManaFamiliarActionPayload.REVEAL));
    }

    private ManaFamiliarNetwork() {}
}
