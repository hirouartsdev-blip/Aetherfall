package dev.arcanum.irons.tuning.catalog;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.UUID;

/** Requests carry only spell identifiers and server-issued context/revisions, never a level or price. */
public record PlayerCatalogRequestPayload(Operation operation, UUID requestId, UUID contextToken,
                                          long expectedAccessRevision, long expectedOrderRevision,
                                          String cursor, int pageSize, ResourceLocation spellId,
                                          ResourceLocation beforeSpellId) implements CustomPacketPayload {
    public enum Operation { OPEN, PAGE, CLOSE, SELECT, CAST, MOVE }
    public static final UUID ZERO_UUID = PlayerCatalogEntry.ZERO_UUID;
    public static final ResourceLocation NO_SELECTION = PlayerCatalogEntry.NO_SELECTION;
    public static final int MAX_PAGE_SIZE = CatalogWire.MAX_PAGE_SIZE;

    public PlayerCatalogRequestPayload {
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(contextToken, "contextToken");
        CatalogWire.checkText(cursor, CatalogWire.MAX_CURSOR_LENGTH, "cursor");
        CatalogWire.checkId(spellId);
        if (beforeSpellId != null) CatalogWire.checkId(beforeSpellId);
        if (expectedAccessRevision < 0 || expectedOrderRevision < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE)
            throw new IllegalArgumentException("Invalid catalog request header");
        if ((operation == Operation.SELECT || operation == Operation.CAST || operation == Operation.MOVE)
                && NO_SELECTION.equals(spellId))
            throw new IllegalArgumentException("Missing catalog spell selection");
        if (NO_SELECTION.equals(beforeSpellId))
            throw new IllegalArgumentException("Invalid catalog move target");
    }

    public static final Type<PlayerCatalogRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "player_catalog_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCatalogRequestPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, request) -> {
                buffer.writeEnum(request.operation);
                buffer.writeUUID(request.requestId);
                buffer.writeUUID(request.contextToken);
                buffer.writeVarLong(request.expectedAccessRevision);
                buffer.writeVarLong(request.expectedOrderRevision);
                buffer.writeUtf(request.cursor, CatalogWire.MAX_CURSOR_LENGTH);
                buffer.writeVarInt(request.pageSize);
                CatalogWire.writeId(buffer, request.spellId);
                buffer.writeBoolean(request.beforeSpellId != null);
                if (request.beforeSpellId != null) CatalogWire.writeId(buffer, request.beforeSpellId);
            }, buffer -> {
                Operation operation = CatalogWire.readEnum(buffer, Operation.class);
                UUID request = buffer.readUUID();
                UUID context = buffer.readUUID();
                long accessRevision = CatalogWire.revision(buffer.readVarLong());
                long orderRevision = CatalogWire.revision(buffer.readVarLong());
                String cursor = buffer.readUtf(CatalogWire.MAX_CURSOR_LENGTH);
                int pageSize = CatalogWire.bounded(buffer.readVarInt(), 1, MAX_PAGE_SIZE, "page size");
                ResourceLocation id = CatalogWire.readId(buffer);
                ResourceLocation before = buffer.readBoolean() ? CatalogWire.readId(buffer) : null;
                try {
                    return new PlayerCatalogRequestPayload(operation, request, context, accessRevision,
                            orderRevision, cursor, pageSize, id, before);
                } catch (IllegalArgumentException failure) {
                    throw new DecoderException("Invalid catalog request", failure);
                }
            });

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
