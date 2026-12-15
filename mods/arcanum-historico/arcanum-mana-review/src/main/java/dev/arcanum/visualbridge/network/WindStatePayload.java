package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Aperture is the radius in metres at the end of the cone; strength is force in newtons. */
public record WindStatePayload(ResourceLocation dimension, int playerId, boolean active,
                               float strength, float reach, float aperture) implements CustomPacketPayload {
    public static final Type<WindStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "wind_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WindStatePayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeResourceLocation(value.dimension());
                buf.writeVarInt(value.playerId());
                buf.writeBoolean(value.active());
                buf.writeFloat(value.strength());
                buf.writeFloat(value.reach());
                buf.writeFloat(value.aperture());
            },
            buf -> new WindStatePayload(buf.readResourceLocation(), buf.readVarInt(), buf.readBoolean(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat()));
    @Override public Type<WindStatePayload> type() { return TYPE; }
}
