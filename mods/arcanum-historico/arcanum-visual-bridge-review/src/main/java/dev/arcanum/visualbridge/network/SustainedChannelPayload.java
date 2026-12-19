package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;

/** Hold intent only. No target UUID, radius, damage or mana is accepted from a client. */
public record SustainedChannelPayload(boolean active, InteractionHand hand) implements CustomPacketPayload {
    public static final Type<SustainedChannelPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "sustained_channel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SustainedChannelPayload> CODEC = StreamCodec.of(
            (buf, value) -> { buf.writeBoolean(value.active()); buf.writeEnum(value.hand()); },
            buf -> new SustainedChannelPayload(buf.readBoolean(), buf.readEnum(InteractionHand.class)));
    @Override public Type<SustainedChannelPayload> type() { return TYPE; }
}
