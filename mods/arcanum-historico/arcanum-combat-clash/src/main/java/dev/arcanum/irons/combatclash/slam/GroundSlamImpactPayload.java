package dev.arcanum.irons.combatclash.slam;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record GroundSlamImpactPayload(ResourceLocation dimension, double x, double y, double z, float radius, long seed,
        GroundSlamImpactKind impactKind, float attackYaw)
        implements CustomPacketPayload {
    public static final Type<GroundSlamImpactPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "ground_slam_impact"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GroundSlamImpactPayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> { b.writeResourceLocation(p.dimension); b.writeDouble(p.x); b.writeDouble(p.y); b.writeDouble(p.z); b.writeFloat(p.radius); b.writeLong(p.seed); b.writeByte(p.impactKind.id()); b.writeFloat(p.attackYaw); },
            b -> new GroundSlamImpactPayload(b.readResourceLocation(), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readLong(), GroundSlamImpactKind.fromId(b.readUnsignedByte()), b.readFloat()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
