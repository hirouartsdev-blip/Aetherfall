package dev.arcanum.visualbridge.network;

import com.hollingsworth.arsnouveau.common.network.TickEmitterPacket;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Marks the original Ars projectile resolve particles for a per-client visual decision.
 * Carries Ars' original packet using its original codec, so disabled clients retain its visuals.
 */
public record OriginalResolvePayload(ResourceLocation dimension, TickEmitterPacket original)
        implements CustomPacketPayload {
    public static final Type<OriginalResolvePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "original_fire_resolve"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OriginalResolvePayload> CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeResourceLocation(value.dimension());
                TickEmitterPacket.CODEC.encode(buffer, value.original());
            },
            buffer -> new OriginalResolvePayload(buffer.readResourceLocation(), TickEmitterPacket.CODEC.decode(buffer)));

    @Override
    public Type<OriginalResolvePayload> type() {
        return TYPE;
    }
}
