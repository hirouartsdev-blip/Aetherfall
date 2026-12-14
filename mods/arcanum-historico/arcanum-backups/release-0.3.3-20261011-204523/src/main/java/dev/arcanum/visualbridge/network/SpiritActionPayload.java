package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** No client-supplied mana, scale, identity, color or talents. */
public record SpiritActionPayload(byte action) implements CustomPacketPayload {
    public static final Type<SpiritActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "spirit_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpiritActionPayload> CODEC = StreamCodec.of(
            (b, p) -> b.writeByte(p.action), b -> new SpiritActionPayload(b.readByte()));
    @Override public Type<SpiritActionPayload> type() { return TYPE; }
}
