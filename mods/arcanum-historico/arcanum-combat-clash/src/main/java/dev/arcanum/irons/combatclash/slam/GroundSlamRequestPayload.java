package dev.arcanum.irons.combatclash.slam;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Explicit airborne attack intent only. Cannot launch from the ground; no target, location, velocity, time or damage. */
public record GroundSlamRequestPayload() implements CustomPacketPayload {
    public static final Type<GroundSlamRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "ground_slam_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GroundSlamRequestPayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> {}, b -> new GroundSlamRequestPayload());
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
