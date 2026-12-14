package dev.arcanum.irons.hurricane.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** Presentation events describe server-confirmed transitions, never client proximity guesses. */
public record HurricaneTargetPayload(int fieldEntityId, UUID fieldUUID, int targetEntityId, UUID targetUUID,
        ResourceLocation dimension, Phase phase, long sequence) implements CustomPacketPayload {
    public enum Phase { CAPTURED, RELEASED_TARGET, ESCAPED_EDGE, STOPPED_CAPTURE }
    public static final Type<HurricaneTargetPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane_target"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HurricaneTargetPayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeVarInt(p.fieldEntityId); b.writeUUID(p.fieldUUID); b.writeVarInt(p.targetEntityId); b.writeUUID(p.targetUUID);
                b.writeResourceLocation(p.dimension); b.writeEnum(p.phase); b.writeVarLong(p.sequence);
            }, b -> new HurricaneTargetPayload(b.readVarInt(), b.readUUID(), b.readVarInt(), b.readUUID(),
                    b.readResourceLocation(), b.readEnum(Phase.class), b.readVarLong()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
