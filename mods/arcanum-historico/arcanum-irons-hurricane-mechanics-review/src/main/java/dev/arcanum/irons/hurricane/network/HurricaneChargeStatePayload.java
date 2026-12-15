package dev.arcanum.irons.hurricane.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** Sequence increases across casts for this player until disconnect, not just within one cast. */
public record HurricaneChargeStatePayload(UUID castId, UUID playerUUID, int playerId,
        ResourceLocation dimension, ResourceLocation spellId, Phase phase, long sequence,
        int elapsedTicks, int requiredTicks, int fieldEntityId) implements CustomPacketPayload {
    public enum Phase { PREPARING, READY, RELEASED, CANCELLED }
    public static final Type<HurricaneChargeStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane_charge_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HurricaneChargeStatePayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeUUID(p.castId); b.writeUUID(p.playerUUID); b.writeVarInt(p.playerId);
                b.writeResourceLocation(p.dimension); b.writeResourceLocation(p.spellId); b.writeEnum(p.phase);
                b.writeVarLong(p.sequence); b.writeVarInt(p.elapsedTicks); b.writeVarInt(p.requiredTicks); b.writeVarInt(p.fieldEntityId);
            }, b -> new HurricaneChargeStatePayload(b.readUUID(), b.readUUID(), b.readVarInt(), b.readResourceLocation(),
                    b.readResourceLocation(), b.readEnum(Phase.class), b.readVarLong(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
