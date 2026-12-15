package dev.arcanum.irons.manacolor.visual;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;

/** Colors are explicit server snapshots; size/codec failures leave the complete original packet intact. */
public final class SpellManaVisuals {
    private static final Set<String> NATIVE_NAMESPACES = Set.of("irons_spellbooks", "ironsable", "wind_spellbooks");
    public static boolean supports(ResourceLocation payloadId) {
        return payloadId != null && NATIVE_NAMESPACES.contains(payloadId.getNamespace());
    }

    public static Packet<?> wrap(Packet<?> packet, ResourceLocation dimension, ManaCastColor color, RegistryAccess registries) {
        if (color == null || !(packet instanceof ClientboundCustomPayloadPacket original)
                || !supports(original.payload().type().id())) return packet;
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(
                Unpooled.buffer(128, SpellManaVisualPayload.MAX_BODY_BYTES), registries);
        try {
            // NeoForge's gameplay codec resolves registered mod codecs through NetworkRegistry.getCodec.
            ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.encode(buffer, original);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            return new ClientboundCustomPayloadPacket(new SpellManaVisualPayload(dimension, color, bytes));
        } catch (RuntimeException unsupportedOrTooLarge) {
            return packet;
        } finally { buffer.release(); }
    }

    public static void dispatch(SpellManaVisualPayload payload, ResourceLocation currentDimension, Runnable originalHandler) {
        // State payloads can also travel in this envelope. Preserve native handling on a dimension transition.
        if (payload.dimension().equals(currentDimension)) {
            try (var ignored = SpellManaColorContext.push(payload.color())) { originalHandler.run(); }
        } else originalHandler.run();
    }
    private SpellManaVisuals() { }
}
