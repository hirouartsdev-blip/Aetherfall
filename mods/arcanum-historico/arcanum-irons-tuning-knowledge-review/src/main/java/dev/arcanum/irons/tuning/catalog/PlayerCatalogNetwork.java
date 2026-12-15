package dev.arcanum.irons.tuning.catalog;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Common facade; the catalog UI installs its callback without loading client classes on the server. */
public final class PlayerCatalogNetwork {
    public static final int DEFAULT_PAGE_SIZE = PlayerCatalogRequestPayload.MAX_PAGE_SIZE;
    public static Consumer<PlayerCatalogStatePayload> CLIENT_STATE = ignored -> {};
    public static Consumer<BookKnowledgeStatePayload> CLIENT_BOOK_KNOWLEDGE = ignored -> {};

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(PlayerCatalogRequestPayload.TYPE, PlayerCatalogRequestPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> PlayerCatalogService.handle(payload, context.player())));
        registrar.playToClient(PlayerCatalogStatePayload.TYPE, PlayerCatalogStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_STATE.accept(payload)));
        registrar.playToClient(BookKnowledgeStatePayload.TYPE, BookKnowledgeStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> CLIENT_BOOK_KNOWLEDGE.accept(payload)));
    }

    public static UUID open(int pageSize) {
        UUID request = UUID.randomUUID();
        PacketDistributor.sendToServer(new PlayerCatalogRequestPayload(PlayerCatalogRequestPayload.Operation.OPEN,
                request, PlayerCatalogRequestPayload.ZERO_UUID, 0L, 0L, "", pageSize,
                PlayerCatalogRequestPayload.NO_SELECTION, null));
        return request;
    }

    public static UUID page(PlayerCatalogStatePayload state, String cursor) {
        return send(PlayerCatalogRequestPayload.Operation.PAGE, state, cursor,
                PlayerCatalogRequestPayload.NO_SELECTION, null);
    }

    public static UUID select(PlayerCatalogStatePayload state, ResourceLocation spellId) {
        return send(PlayerCatalogRequestPayload.Operation.SELECT, state, "", spellId, null);
    }

    public static UUID cast(PlayerCatalogStatePayload state, ResourceLocation spellId) {
        return send(PlayerCatalogRequestPayload.Operation.CAST, state, "", spellId, null);
    }

    public static UUID move(PlayerCatalogStatePayload state, ResourceLocation spellId, ResourceLocation beforeSpellId) {
        return send(PlayerCatalogRequestPayload.Operation.MOVE, state, "", spellId, beforeSpellId);
    }

    public static UUID close(PlayerCatalogStatePayload state) {
        return send(PlayerCatalogRequestPayload.Operation.CLOSE, state, "",
                PlayerCatalogRequestPayload.NO_SELECTION, null);
    }

    private static UUID send(PlayerCatalogRequestPayload.Operation operation, PlayerCatalogStatePayload state,
                             String cursor, ResourceLocation spellId, ResourceLocation beforeSpellId) {
        Objects.requireNonNull(state, "state");
        UUID request = UUID.randomUUID();
        PacketDistributor.sendToServer(new PlayerCatalogRequestPayload(operation, request, state.contextToken(),
                state.accessRevision(), state.orderRevision(), cursor, DEFAULT_PAGE_SIZE, spellId, beforeSpellId));
        return request;
    }

    private PlayerCatalogNetwork() {}
}
