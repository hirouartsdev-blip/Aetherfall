package dev.arcanum.irons.armedguard;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ArmedGuardStatePayload(UUID owner, ResourceLocation dimension, boolean unlocked, boolean guarding,
                                     float load, float capacity, int brokenTicks, int blockSerial) implements CustomPacketPayload {
    public static final Type<ArmedGuardStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "armed_guard_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ArmedGuardStatePayload> STREAM_CODEC = StreamCodec.of(
        (b, p) -> { b.writeUUID(p.owner); b.writeResourceLocation(p.dimension); b.writeBoolean(p.unlocked); b.writeBoolean(p.guarding);
                    b.writeFloat(p.load); b.writeFloat(p.capacity); b.writeVarInt(p.brokenTicks); b.writeVarInt(p.blockSerial); },
        b -> new ArmedGuardStatePayload(b.readUUID(), b.readResourceLocation(), b.readBoolean(), b.readBoolean(),
                                       b.readFloat(), b.readFloat(), b.readVarInt(), b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
