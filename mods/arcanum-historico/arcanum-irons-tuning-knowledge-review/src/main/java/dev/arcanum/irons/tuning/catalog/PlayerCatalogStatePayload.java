package dev.arcanum.irons.tuning.catalog;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Authoritative page and acknowledgement stream, separate from physical tuning pages/SAVE/ACK. */
public record PlayerCatalogStatePayload(UUID requestId, Status status, String reason, UUID contextToken,
                                        long accessRevision, long orderRevision, ResourceLocation selectedSpellId,
                                        List<PlayerCatalogEntry> entries, int totalEntries,
                                        String previousCursor, String nextCursor) implements CustomPacketPayload {
    public enum Status { OPENED, PAGE, CLOSED, SELECTED, CAST_STARTED, ORDER_SAVED, NO_CHANGE, REJECTED }
    public static final int MAX_PAGE_SIZE = CatalogWire.MAX_PAGE_SIZE;
    public static final int MAX_TOTAL_ENTRIES = CatalogWire.MAX_ENTRIES;

    public PlayerCatalogStatePayload {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(contextToken, "contextToken");
        CatalogWire.checkText(reason, CatalogWire.MAX_REASON_LENGTH, "reason");
        CatalogWire.checkId(selectedSpellId);
        CatalogWire.checkText(previousCursor, CatalogWire.MAX_CURSOR_LENGTH, "previous cursor");
        CatalogWire.checkText(nextCursor, CatalogWire.MAX_CURSOR_LENGTH, "next cursor");
        entries = List.copyOf(entries);
        if (accessRevision < 0 || orderRevision < 0 || entries.size() > MAX_PAGE_SIZE
                || totalEntries < entries.size() || totalEntries > MAX_TOTAL_ENTRIES)
            throw new IllegalArgumentException("Invalid catalog state header");
    }

    public static final Type<PlayerCatalogStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "player_catalog_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCatalogStatePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, state) -> {
                buffer.writeUUID(state.requestId);
                buffer.writeEnum(state.status);
                buffer.writeUtf(state.reason, CatalogWire.MAX_REASON_LENGTH);
                buffer.writeUUID(state.contextToken);
                buffer.writeVarLong(state.accessRevision);
                buffer.writeVarLong(state.orderRevision);
                CatalogWire.writeId(buffer, state.selectedSpellId);
                buffer.writeVarInt(state.entries.size());
                for (PlayerCatalogEntry entry : state.entries) PlayerCatalogEntry.STREAM_CODEC.encode(buffer, entry);
                buffer.writeVarInt(state.totalEntries);
                buffer.writeUtf(state.previousCursor, CatalogWire.MAX_CURSOR_LENGTH);
                buffer.writeUtf(state.nextCursor, CatalogWire.MAX_CURSOR_LENGTH);
            }, buffer -> {
                UUID request = buffer.readUUID();
                Status status = CatalogWire.readEnum(buffer, Status.class);
                String reason = buffer.readUtf(CatalogWire.MAX_REASON_LENGTH);
                UUID context = buffer.readUUID();
                long accessRevision = CatalogWire.revision(buffer.readVarLong());
                long orderRevision = CatalogWire.revision(buffer.readVarLong());
                ResourceLocation selected = CatalogWire.readId(buffer);
                int count = CatalogWire.bounded(buffer.readVarInt(), 0, MAX_PAGE_SIZE, "page count");
                List<PlayerCatalogEntry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) entries.add(PlayerCatalogEntry.STREAM_CODEC.decode(buffer));
                int total = CatalogWire.bounded(buffer.readVarInt(), count, MAX_TOTAL_ENTRIES, "total entries");
                String previous = buffer.readUtf(CatalogWire.MAX_CURSOR_LENGTH);
                String next = buffer.readUtf(CatalogWire.MAX_CURSOR_LENGTH);
                try {
                    return new PlayerCatalogStatePayload(request, status, reason, context, accessRevision,
                            orderRevision, selected, entries, total, previous, next);
                } catch (IllegalArgumentException failure) {
                    throw new DecoderException("Invalid catalog state", failure);
                }
            });

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
