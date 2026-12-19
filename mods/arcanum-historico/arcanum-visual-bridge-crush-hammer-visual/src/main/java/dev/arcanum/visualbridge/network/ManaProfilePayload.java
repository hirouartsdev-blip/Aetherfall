package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** Identity/visual state only. The existing Ars mana packet still owns its HUD and attachment. */
public record ManaProfilePayload(UUID player, ResourceLocation dimension, int birthMana, int color, String affinity, String tier,
                                 double maximumMana, double currentMana, boolean visible, int revealRemaining,
                                 int revealDuration, float scaleLimit) implements CustomPacketPayload {
    public static final Type<ManaProfilePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "mana_profile"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ManaProfilePayload> CODEC = StreamCodec.of(
            (b, p) -> { b.writeUUID(p.player); b.writeResourceLocation(p.dimension); b.writeVarInt(p.birthMana);
                b.writeInt(p.color); b.writeUtf(p.affinity, 32); b.writeUtf(p.tier, 32); b.writeDouble(p.maximumMana); b.writeDouble(p.currentMana);
                b.writeBoolean(p.visible); b.writeVarInt(p.revealRemaining); b.writeVarInt(p.revealDuration); b.writeFloat(p.scaleLimit); },
            b -> new ManaProfilePayload(b.readUUID(), b.readResourceLocation(), b.readVarInt(), b.readInt(), b.readUtf(32), b.readUtf(32),
                    b.readDouble(), b.readDouble(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readFloat()));
    @Override public Type<ManaProfilePayload> type() { return TYPE; }
}
