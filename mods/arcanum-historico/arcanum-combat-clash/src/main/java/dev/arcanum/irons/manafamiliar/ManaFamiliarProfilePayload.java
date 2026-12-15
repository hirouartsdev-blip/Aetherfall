package dev.arcanum.irons.manafamiliar;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Server-owned visual state for one player's client-rendered mana familiar. */
public record ManaFamiliarProfilePayload(UUID player, ResourceLocation dimension, int rgb,
                                         double maximumMana, double currentMana,
                                         boolean eligible, boolean visible, int revealRemaining,
                                         int revealDuration, float scaleLimit,
                                         int birthMana, int idleTicks, boolean interactionAllowed) implements CustomPacketPayload {
    /** Source compatibility for saved visual probes; the network protocol uses the complete profile. */
    public ManaFamiliarProfilePayload(UUID player, ResourceLocation dimension, int rgb,
                                     double maximumMana, double currentMana, boolean eligible, boolean visible,
                                     int revealRemaining, int revealDuration, float scaleLimit) {
        this(player, dimension, rgb, maximumMana, currentMana, eligible, visible, revealRemaining,
                revealDuration, scaleLimit, (int) Math.clamp(maximumMana, 0, 1_000_000_000), 0, false);
    }
    public static final Type<ManaFamiliarProfilePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "mana_familiar_profile"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ManaFamiliarProfilePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeUUID(payload.player);
                buffer.writeResourceLocation(payload.dimension);
                buffer.writeInt(payload.rgb);
                buffer.writeDouble(payload.maximumMana);
                buffer.writeDouble(payload.currentMana);
                buffer.writeBoolean(payload.eligible);
                buffer.writeBoolean(payload.visible);
                buffer.writeVarInt(payload.revealRemaining);
                buffer.writeVarInt(payload.revealDuration);
                buffer.writeFloat(payload.scaleLimit);
                buffer.writeVarInt(payload.birthMana);
                buffer.writeVarInt(payload.idleTicks);
                buffer.writeBoolean(payload.interactionAllowed);
            },
            buffer -> new ManaFamiliarProfilePayload(buffer.readUUID(), buffer.readResourceLocation(), buffer.readInt(),
                    buffer.readDouble(), buffer.readDouble(), buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readFloat(),
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean()));

    public ManaFamiliarProfilePayload {
        if (player == null || dimension == null || rgb < 0 || rgb > 0xFFFFFF
                || !Double.isFinite(maximumMana) || !Double.isFinite(currentMana)
                || maximumMana < 0 || currentMana < 0 || currentMana > maximumMana
                || revealRemaining < 0 || revealDuration < 1 || revealRemaining > revealDuration
                || !Float.isFinite(scaleLimit) || scaleLimit < 1 || scaleLimit > 12
                || birthMana < 0 || birthMana > 1_000_000_000 || idleTicks < 0) {
            throw new IllegalArgumentException("Invalid mana familiar visual snapshot");
        }
        if (!eligible) visible = false;
        if (!eligible || !visible || revealRemaining > 0) interactionAllowed = false;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
