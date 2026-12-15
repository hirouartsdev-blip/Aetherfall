package dev.arcanum.irons.manafamiliar;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client request for the legacy toggle (0) or timed reveal (1). */
public record ManaFamiliarActionPayload(byte action) implements CustomPacketPayload {
    public static final byte TOGGLE = 0;
    public static final byte REVEAL = 1;
    public static final Type<ManaFamiliarActionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "mana_familiar_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ManaFamiliarActionPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> buffer.writeByte(payload.action),
            buffer -> new ManaFamiliarActionPayload(buffer.readByte()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
