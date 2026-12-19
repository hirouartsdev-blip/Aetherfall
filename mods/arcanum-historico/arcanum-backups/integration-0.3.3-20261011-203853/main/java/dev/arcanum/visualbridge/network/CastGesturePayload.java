package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record CastGesturePayload(ResourceLocation dimension, int playerId) implements CustomPacketPayload {
    public static final Type<CastGesturePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "cast_gesture"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CastGesturePayload> CODEC = StreamCodec.of(
            (buf, value) -> { buf.writeResourceLocation(value.dimension()); buf.writeVarInt(value.playerId()); },
            buf -> new CastGesturePayload(buf.readResourceLocation(), buf.readVarInt()));
    @Override public Type<CastGesturePayload> type() { return TYPE; }
}
