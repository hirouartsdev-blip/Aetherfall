package dev.arcanum.irons.combatclash.slam;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Discrete input intent only. 0 cancels, 1 holds/renews, 2 releases. No client time, pitch, position or power. */
public record GroundSlamChargePayload(byte action, byte forward, byte strafe) implements CustomPacketPayload {
    public static final Type<GroundSlamChargePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "ground_slam_charge"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GroundSlamChargePayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> { b.writeByte(p.action); b.writeByte(p.forward); b.writeByte(p.strafe); },
            b -> new GroundSlamChargePayload(b.readByte(), b.readByte(), b.readByte()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
