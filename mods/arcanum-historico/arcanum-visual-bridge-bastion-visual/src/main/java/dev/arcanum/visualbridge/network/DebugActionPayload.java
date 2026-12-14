package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Requests are never trusted to target another UUID or grant permission. */
public record DebugActionPayload(byte action, int value) implements CustomPacketPayload {
    public static final Type<DebugActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "debug_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DebugActionPayload> CODEC = StreamCodec.of(
            (b,p) -> { b.writeByte(p.action); b.writeInt(p.value); }, b -> new DebugActionPayload(b.readByte(), b.readInt()));
    @Override public Type<DebugActionPayload> type() { return TYPE; }
}
