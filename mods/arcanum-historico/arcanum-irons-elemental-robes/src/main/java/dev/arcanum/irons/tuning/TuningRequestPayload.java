package dev.arcanum.irons.tuning;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;
import java.util.Objects;

/** Requests never contain a client-supplied mana price or spell level. */
public record TuningRequestPayload(Operation operation, UUID requestId, UUID sessionToken,
                                   UUID bookId, int expectedRevision, ResourceLocation spellId,
                                   SpellParameters parameters) implements CustomPacketPayload {
    public enum Operation { OPEN, PREVIEW, SAVE, CLOSE, EQUIP }
    public TuningRequestPayload {
        Objects.requireNonNull(operation); Objects.requireNonNull(requestId); Objects.requireNonNull(sessionToken);
        Objects.requireNonNull(bookId); Objects.requireNonNull(spellId); Objects.requireNonNull(parameters);
        if (expectedRevision < 0 || spellId.toString().length() > BookSpellTuning.MAX_SPELL_ID_LENGTH)
            throw new IllegalArgumentException("Invalid tuning request header");
    }
    public static final Type<TuningRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "tuning_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuningRequestPayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeEnum(p.operation); b.writeUUID(p.requestId); b.writeUUID(p.sessionToken);
                b.writeUUID(p.bookId); b.writeVarInt(p.expectedRevision); b.writeResourceLocation(p.spellId);
                SpellParameters.STREAM_CODEC.encode(b, p.parameters);
            }, b -> new TuningRequestPayload(b.readEnum(Operation.class), b.readUUID(), b.readUUID(),
                    b.readUUID(), b.readVarInt(), b.readResourceLocation(), SpellParameters.STREAM_CODEC.decode(b)));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
