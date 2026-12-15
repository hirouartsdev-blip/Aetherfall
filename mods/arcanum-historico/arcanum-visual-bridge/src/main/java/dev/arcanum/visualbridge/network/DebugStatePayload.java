package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DebugStatePayload(ManaProfilePayload profile, int bonus) implements CustomPacketPayload {
    public static final Type<DebugStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "debug_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DebugStatePayload> CODEC = StreamCodec.of(
            (b,p) -> { ManaProfilePayload.CODEC.encode(b, p.profile); b.writeInt(p.bonus); },
            b -> new DebugStatePayload(ManaProfilePayload.CODEC.decode(b), b.readInt()));
    @Override public Type<DebugStatePayload> type() { return TYPE; }
}
