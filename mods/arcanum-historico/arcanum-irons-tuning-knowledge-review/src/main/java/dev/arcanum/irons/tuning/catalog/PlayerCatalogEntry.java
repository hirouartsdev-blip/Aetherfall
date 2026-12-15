package dev.arcanum.irons.tuning.catalog;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.UUID;

/** One deduplicated spell; logical order never changes its canonical physical book slot. */
public record PlayerCatalogEntry(ResourceLocation spellId, int physicalSlot, int bookBaseLevel,
                                 int learnedBaseLevel, int authorizedBaseLevel, int resolvedCastBaseLevel,
                                 int originFlags, KnowledgeState knowledge, Availability availability,
                                 int logicalIndex) {
    public static final int BOOK = 1;
    public static final int PLAYER_UNLOCK = 2;
    public static final UUID ZERO_UUID = new UUID(0L, 0L);
    public static final ResourceLocation NO_SELECTION = ResourceLocation.fromNamespaceAndPath("arcanum", "none");

    public PlayerCatalogEntry {
        CatalogWire.checkId(spellId);
        Objects.requireNonNull(knowledge, "knowledge");
        Objects.requireNonNull(availability, "availability");
        if (NO_SELECTION.equals(spellId) || physicalSlot < -1 || physicalSlot >= CatalogWire.MAX_ENTRIES
                || bookBaseLevel < 0 || learnedBaseLevel < 0 || authorizedBaseLevel < 0 || resolvedCastBaseLevel < 0
                || originFlags < 1 || (originFlags & ~(BOOK | PLAYER_UNLOCK)) != 0
                || logicalIndex < 0 || logicalIndex >= CatalogWire.MAX_ENTRIES)
            throw new IllegalArgumentException("Invalid catalog entry");
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerCatalogEntry> STREAM_CODEC = StreamCodec.of(
            (buffer, entry) -> {
                CatalogWire.writeId(buffer, entry.spellId);
                buffer.writeVarInt(entry.physicalSlot);
                buffer.writeVarInt(entry.bookBaseLevel);
                buffer.writeVarInt(entry.learnedBaseLevel);
                buffer.writeVarInt(entry.authorizedBaseLevel);
                buffer.writeVarInt(entry.resolvedCastBaseLevel);
                buffer.writeVarInt(entry.originFlags);
                buffer.writeEnum(entry.knowledge);
                buffer.writeEnum(entry.availability);
                buffer.writeVarInt(entry.logicalIndex);
            }, buffer -> {
                ResourceLocation id = CatalogWire.readId(buffer);
                int slot = buffer.readVarInt();
                int bookLevel = buffer.readVarInt();
                int learnedLevel = buffer.readVarInt();
                int authorizedLevel = buffer.readVarInt();
                int resolvedLevel = buffer.readVarInt();
                int origins = buffer.readVarInt();
                KnowledgeState knowledge = CatalogWire.readEnum(buffer, KnowledgeState.class);
                Availability availability = CatalogWire.readEnum(buffer, Availability.class);
                int index = buffer.readVarInt();
                try {
                    return new PlayerCatalogEntry(id, slot, bookLevel, learnedLevel, authorizedLevel,
                            resolvedLevel, origins, knowledge, availability, index);
                } catch (IllegalArgumentException failure) {
                    throw new DecoderException("Invalid catalog entry", failure);
                }
            });
}
