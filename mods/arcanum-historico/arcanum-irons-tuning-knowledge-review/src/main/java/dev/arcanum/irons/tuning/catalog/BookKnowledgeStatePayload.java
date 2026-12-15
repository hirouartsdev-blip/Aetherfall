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

/** Knowledge for every physical tuning page, correlated to the same server response and book revision. */
public record BookKnowledgeStatePayload(UUID requestId, UUID sessionToken, UUID bookId,
                                        int bookRevision, List<Entry> entries) implements CustomPacketPayload {
    public record Entry(int physicalSlot, ResourceLocation spellId, KnowledgeState knowledge,
                        Availability availability) {
        public Entry {
            CatalogWire.checkId(spellId);
            Objects.requireNonNull(knowledge, "knowledge");
            Objects.requireNonNull(availability, "availability");
            if (physicalSlot < 0 || physicalSlot >= CatalogWire.MAX_PAGE_SIZE
                    || PlayerCatalogEntry.NO_SELECTION.equals(spellId))
                throw new IllegalArgumentException("Invalid book knowledge entry");
        }
    }

    public BookKnowledgeStatePayload {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(sessionToken, "sessionToken");
        Objects.requireNonNull(bookId, "bookId");
        entries = List.copyOf(entries);
        if (bookRevision < 0 || entries.size() > CatalogWire.MAX_PAGE_SIZE)
            throw new IllegalArgumentException("Invalid book knowledge header");
    }

    public static final Type<BookKnowledgeStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "book_knowledge_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BookKnowledgeStatePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, state) -> {
                buffer.writeUUID(state.requestId);
                buffer.writeUUID(state.sessionToken);
                buffer.writeUUID(state.bookId);
                buffer.writeVarInt(state.bookRevision);
                buffer.writeVarInt(state.entries.size());
                for (Entry entry : state.entries) {
                    buffer.writeVarInt(entry.physicalSlot);
                    CatalogWire.writeId(buffer, entry.spellId);
                    buffer.writeEnum(entry.knowledge);
                    buffer.writeEnum(entry.availability);
                }
            }, buffer -> {
                UUID request = buffer.readUUID();
                UUID session = buffer.readUUID();
                UUID book = buffer.readUUID();
                int revision = CatalogWire.bounded(buffer.readVarInt(), 0, Integer.MAX_VALUE, "book revision");
                int count = CatalogWire.bounded(buffer.readVarInt(), 0, CatalogWire.MAX_PAGE_SIZE, "book entry count");
                List<Entry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int slot = CatalogWire.bounded(buffer.readVarInt(), 0, CatalogWire.MAX_PAGE_SIZE - 1, "physical slot");
                    ResourceLocation id = CatalogWire.readId(buffer);
                    KnowledgeState knowledge = CatalogWire.readEnum(buffer, KnowledgeState.class);
                    Availability availability = CatalogWire.readEnum(buffer, Availability.class);
                    try {
                        entries.add(new Entry(slot, id, knowledge, availability));
                    } catch (IllegalArgumentException failure) {
                        throw new DecoderException("Invalid book knowledge entry", failure);
                    }
                }
                return new BookKnowledgeStatePayload(request, session, book, revision, entries);
            });

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
