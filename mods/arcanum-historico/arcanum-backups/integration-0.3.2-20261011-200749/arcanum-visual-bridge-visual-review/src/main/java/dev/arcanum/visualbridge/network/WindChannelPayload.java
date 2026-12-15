package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;

/** Only the hold/release intent crosses the network; the server owns aim, mana and force. */
public record WindChannelPayload(boolean active, InteractionHand hand) implements CustomPacketPayload {
    public static final Type<WindChannelPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "wind_channel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WindChannelPayload> CODEC = StreamCodec.of(
            (buf, value) -> { buf.writeBoolean(value.active()); buf.writeEnum(value.hand()); },
            buf -> new WindChannelPayload(buf.readBoolean(), buf.readEnum(InteractionHand.class)));
    public WindChannelPayload(boolean active) { this(active, InteractionHand.MAIN_HAND); }
    @Override public Type<WindChannelPayload> type() { return TYPE; }
}
