package dev.aetherfall.impact;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Only the affected player receives the meter; identity and dimension reject old-world packets. */
public record ImpactStatePayload(UUID playerId, int entityId, ResourceLocation dimension,
                                 int percent, boolean ragdolled) implements CustomPacketPayload {
    public static final Type<ImpactStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ImpactBalance.MOD_ID, "impact_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ImpactStatePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeUUID(payload.playerId());
                buffer.writeVarInt(payload.entityId());
                buffer.writeResourceLocation(payload.dimension());
                buffer.writeByte(payload.percent());
                buffer.writeBoolean(payload.ragdolled());
            }, buffer -> {
                UUID playerId = buffer.readUUID();
                int entityId = buffer.readVarInt();
                ResourceLocation dimension = buffer.readResourceLocation();
                int percent = buffer.readUnsignedByte();
                boolean ragdolled = buffer.readBoolean();
                if (entityId < 0 || percent > 100) {
                    throw new DecoderException("Invalid impact meter state");
                }
                return new ImpactStatePayload(playerId, entityId, dimension, percent, ragdolled);
            });

    public ImpactStatePayload {
        if (playerId == null || dimension == null || entityId < 0 || percent < 0 || percent > 100) {
            throw new IllegalArgumentException("Invalid impact meter state");
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
