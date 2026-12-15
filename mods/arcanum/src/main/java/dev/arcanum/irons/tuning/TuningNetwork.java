package dev.arcanum.irons.tuning;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Common network facade: client UI installs the callback; server code loads no client classes. */
public final class TuningNetwork {
    public static Consumer<TuningStatePayload> CLIENT_STATE = ignored -> {};
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("3");
        registrar.playToServer(TuningRequestPayload.TYPE, TuningRequestPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> TuningService.handle(payload, context.player())));
        registrar.playToClient(TuningStatePayload.TYPE, TuningStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_STATE.accept(payload)));
    }
    public static UUID open() {
        UUID request = UUID.randomUUID();
        PacketDistributor.sendToServer(new TuningRequestPayload(TuningRequestPayload.Operation.OPEN, request,
                BookSpellTuning.ZERO_UUID, BookSpellTuning.ZERO_UUID, 0, TuningService.FIREBALL_ID, SpellParameters.EMPTY));
        return request;
    }
    public static UUID preview(TuningStatePayload state, ResourceLocation spellId, Map<String, Double> values) {
        return send(TuningRequestPayload.Operation.PREVIEW, state, spellId, values);
    }
    public static UUID save(TuningStatePayload state, ResourceLocation spellId, Map<String, Double> values) {
        return send(TuningRequestPayload.Operation.SAVE, state, spellId, values);
    }
    public static UUID equip(TuningStatePayload state) {
        return send(TuningRequestPayload.Operation.EQUIP, state, state.selectedSpell(), Map.of());
    }
    private static UUID send(TuningRequestPayload.Operation operation, TuningStatePayload state,
                             ResourceLocation spellId, Map<String, Double> values) {
        UUID request = UUID.randomUUID();
        PacketDistributor.sendToServer(new TuningRequestPayload(operation, request, state.sessionToken(),
                state.bookId(), state.revision(), spellId, new SpellParameters(values)));
        return request;
    }
    public static void close(UUID sessionToken) {
        PacketDistributor.sendToServer(new TuningRequestPayload(TuningRequestPayload.Operation.CLOSE, UUID.randomUUID(),
                sessionToken, BookSpellTuning.ZERO_UUID, 0, TuningService.FIREBALL_ID, SpellParameters.EMPTY));
    }
    private TuningNetwork() {}
}
