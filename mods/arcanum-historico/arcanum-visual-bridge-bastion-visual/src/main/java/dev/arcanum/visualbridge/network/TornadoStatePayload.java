package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Position is the centre of the base; radius is the maximum top radius, in blocks. */
public record TornadoStatePayload(int id, ResourceLocation dimension, double x, double y, double z,
                                  float radius, float height, float power, int elements, int remainingTicks,
                                  boolean active) implements CustomPacketPayload {
    public static final Type<TornadoStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "tornado_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TornadoStatePayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.id());
                buf.writeResourceLocation(value.dimension());
                buf.writeDouble(value.x());
                buf.writeDouble(value.y());
                buf.writeDouble(value.z());
                buf.writeFloat(value.radius());
                buf.writeFloat(value.height());
                buf.writeFloat(value.power());
                buf.writeVarInt(value.elements());
                buf.writeVarInt(value.remainingTicks());
                buf.writeBoolean(value.active());
            },
            buf -> new TornadoStatePayload(buf.readVarInt(), buf.readResourceLocation(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
    @Override public Type<TornadoStatePayload> type() { return TYPE; }
}
