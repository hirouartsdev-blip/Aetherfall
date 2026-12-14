package dev.arcanum.irons.combatclash.slam;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record GroundSlamStatePayload(UUID owner, ResourceLocation dimension, int phase, int phaseAge,
        GroundSlamImpactKind impactKind) implements CustomPacketPayload {
    public static final Type<GroundSlamStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "ground_slam_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GroundSlamStatePayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> { b.writeUUID(p.owner); b.writeResourceLocation(p.dimension); b.writeVarInt(p.phase); b.writeVarInt(p.phaseAge); b.writeByte(p.impactKind.id()); },
            b -> new GroundSlamStatePayload(b.readUUID(), b.readResourceLocation(), b.readVarInt(), b.readVarInt(), GroundSlamImpactKind.fromId(b.readUnsignedByte())));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
