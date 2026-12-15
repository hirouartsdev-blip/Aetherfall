package dev.arcanum.irons.hurricane.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** Only an action and server-issued identity: no client prices, levels, vectors or charge time. */
public record HurricaneChargeActionPayload(UUID castId, ResourceLocation dimension, Action action)
        implements CustomPacketPayload {
    public enum Action { HOLD, RELEASE, CANCEL }
    public static final Type<HurricaneChargeActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane_charge_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HurricaneChargeActionPayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> { b.writeUUID(p.castId); b.writeResourceLocation(p.dimension); b.writeEnum(p.action); },
            b -> new HurricaneChargeActionPayload(b.readUUID(), b.readResourceLocation(), b.readEnum(Action.class)));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
