package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** Server snapshot. The centre follows the locked target; the client supplies no gameplay state. */
public record SustainedStatePayload(int ownerId, ResourceLocation dimension, UUID target,
                                    double x, double y, double z, float radius,
                                    boolean ward, boolean active) implements CustomPacketPayload {
    public static final Type<SustainedStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "sustained_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SustainedStatePayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.ownerId()); buf.writeResourceLocation(value.dimension()); buf.writeUUID(value.target());
                buf.writeDouble(value.x()); buf.writeDouble(value.y()); buf.writeDouble(value.z());
                buf.writeFloat(value.radius()); buf.writeBoolean(value.ward()); buf.writeBoolean(value.active());
            },
            buf -> new SustainedStatePayload(buf.readVarInt(), buf.readResourceLocation(), buf.readUUID(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readBoolean(), buf.readBoolean()));
    @Override public Type<SustainedStatePayload> type() { return TYPE; }
}
