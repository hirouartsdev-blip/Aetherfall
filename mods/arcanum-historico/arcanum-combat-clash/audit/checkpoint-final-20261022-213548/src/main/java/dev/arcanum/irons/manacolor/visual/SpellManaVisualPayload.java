package dev.arcanum.irons.manacolor.visual;

import dev.arcanum.irons.manacolor.ManaCastColor;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/** Bounded snapshot around the exact registered native packet bytes, without changing its native codec. */
public final class SpellManaVisualPayload implements CustomPacketPayload {
    public static final int MAX_BODY_BYTES = 1_000_000;
    private static final int MAX_DIMENSION_ID_LENGTH = 256;
    public static final Type<SpellManaVisualPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "mana_native_visual"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellManaVisualPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeResourceLocation(payload.dimension);
                buffer.writeUUID(payload.color.casterId());
                buffer.writeInt(payload.color.rgb());
                buffer.writeByteArray(payload.body);
            }, buffer -> new SpellManaVisualPayload(buffer.readResourceLocation(),
                    new ManaCastColor(buffer.readUUID(), buffer.readInt()), buffer.readByteArray(MAX_BODY_BYTES)));

    private final ResourceLocation dimension;
    private final ManaCastColor color;
    private final byte[] body;

    public SpellManaVisualPayload(ResourceLocation dimension, ManaCastColor color, byte[] body) {
        this.dimension = Objects.requireNonNull(dimension);
        this.color = Objects.requireNonNull(color);
        Objects.requireNonNull(body);
        if (dimension.toString().length() > MAX_DIMENSION_ID_LENGTH || body.length < 1 || body.length > MAX_BODY_BYTES)
            throw new IllegalArgumentException("Invalid native spell visual envelope size");
        this.body = body.clone();
        // Inspect the inner type before allowing its codec to run: our wrappers can never recursively nest.
        RegistryFriendlyByteBuf check = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(this.body), RegistryAccess.EMPTY);
        try {
            if (!SpellManaVisuals.supports(check.readResourceLocation()))
                throw new IllegalArgumentException("Native visual envelope cannot contain this payload namespace");
        } finally { check.release(); }
    }

    public ResourceLocation dimension() { return dimension; }
    public ManaCastColor color() { return color; }
    public byte[] body() { return body.clone(); }

    public ClientboundCustomPayloadPacket decodeOriginal(RegistryAccess registries) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(body), registries);
        try {
            ClientboundCustomPayloadPacket packet = ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.decode(buffer);
            if (buffer.isReadable() || !SpellManaVisuals.supports(packet.payload().type().id()))
                throw new DecoderException("Invalid inner native spell packet");
            // Preserve NeoForge's normal DiscardedPayload fallback when an optional native codec is absent.
            return packet;
        } finally { buffer.release(); }
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
