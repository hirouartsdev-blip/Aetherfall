package dev.arcanum.irons.armedguard;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ArmedGuardHeldPayload(boolean held) implements CustomPacketPayload {
    public static final Type<ArmedGuardHeldPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "armed_guard_held"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ArmedGuardHeldPayload> STREAM_CODEC = StreamCodec.of(
        (b, p) -> b.writeBoolean(p.held), b -> new ArmedGuardHeldPayload(b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
