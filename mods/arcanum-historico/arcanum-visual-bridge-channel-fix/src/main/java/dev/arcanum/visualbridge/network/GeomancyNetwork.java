package dev.arcanum.visualbridge.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.function.Consumer;

/** Client class is assigned only by ClientBootstrap, preserving dedicated-server class loading. */
public final class GeomancyNetwork {
    public static Consumer<GeomancyStatePayload> CLIENT = ignored -> { };
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("geomancy1").playToClient(GeomancyStatePayload.TYPE, GeomancyStatePayload.CODEC,
                (packet, context) -> CLIENT.accept(packet));
    }
    private GeomancyNetwork() { }
}
