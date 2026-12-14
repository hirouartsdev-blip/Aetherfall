package dev.arcanum.visualbridge.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.function.Consumer;

public final class BridgeNetwork {
    // Dedicated servers never load the client implementation.
    public static Consumer<ImpactVisualPayload> CLIENT_IMPACT = ignored -> {};
    public static Consumer<CrushMarkPayload> CLIENT_CRUSH_MARK = ignored -> {};
    public static Consumer<OriginalResolvePayload> CLIENT_ORIGINAL_RESOLVE = ignored -> {};
    public static Consumer<CastGesturePayload> CLIENT_CAST_GESTURE = ignored -> {};
    public static Consumer<DebugStatePayload> CLIENT_DEBUG = ignored -> {};
    public static Consumer<SustainedStatePayload> CLIENT_SUSTAINED = ignored -> {};
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("7");
        registrar.playToServer(SustainedChannelPayload.TYPE, SustainedChannelPayload.CODEC,
                dev.arcanum.visualbridge.sustained.SustainedController::handle);
        registrar.playToClient(SustainedStatePayload.TYPE, SustainedStatePayload.CODEC,
                (payload, context) -> CLIENT_SUSTAINED.accept(payload));
        registrar.playToClient(DebugStatePayload.TYPE, DebugStatePayload.CODEC, (payload, context) -> CLIENT_DEBUG.accept(payload));
        registrar.playToServer(DebugActionPayload.TYPE, DebugActionPayload.CODEC,
                dev.arcanum.visualbridge.progression.DebugController::handle);
        registrar.playToClient(ManaProfilePayload.TYPE, ManaProfilePayload.CODEC,
                (payload, context) -> CLIENT_MANA_PROFILE.accept(payload));
        registrar.playToServer(SpiritActionPayload.TYPE, SpiritActionPayload.CODEC,
                dev.arcanum.visualbridge.progression.ManaProfileController::handle);
        registrar.playToClient(TornadoStatePayload.TYPE, TornadoStatePayload.CODEC,
                (payload, context) -> CLIENT_TORNADO.accept(payload));
        registrar.playToServer(WindChannelPayload.TYPE, WindChannelPayload.CODEC,
                dev.arcanum.visualbridge.server.WindChannelController::handle);
        registrar.playToClient(WindStatePayload.TYPE, WindStatePayload.CODEC,
                (payload, context) -> CLIENT_WIND.accept(payload));
        registrar.playToClient(ImpactVisualPayload.TYPE, ImpactVisualPayload.CODEC,
                (payload, context) -> CLIENT_IMPACT.accept(payload));
        registrar.playToClient(CrushMarkPayload.TYPE, CrushMarkPayload.CODEC,
                (payload, context) -> CLIENT_CRUSH_MARK.accept(payload));
        registrar.playToClient(OriginalResolvePayload.TYPE, OriginalResolvePayload.CODEC,
                (payload, context) -> CLIENT_ORIGINAL_RESOLVE.accept(payload));
        registrar.playToClient(CastGesturePayload.TYPE, CastGesturePayload.CODEC,
                (payload, context) -> CLIENT_CAST_GESTURE.accept(payload));
    }
    private BridgeNetwork() {}
    public static Consumer<WindStatePayload> CLIENT_WIND = ignored -> {};
    public static Consumer<TornadoStatePayload> CLIENT_TORNADO = ignored -> {};
    public static Consumer<ManaProfilePayload> CLIENT_MANA_PROFILE = ignored -> {};
}
