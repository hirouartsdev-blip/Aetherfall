package dev.arcanum.irons.combatclash;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** phase: 0 aborted/draw, 1 contest, 2 first wins, 3 second wins. Positive pressure favors first. */
public record CombatClashStatePayload(int sessionId, int firstId, UUID first, int secondId, UUID second,
        ResourceLocation dimension, float advantage, int ticksRemaining, int phase) implements CustomPacketPayload {
    public static final Type<CombatClashStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "combat_clash_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CombatClashStatePayload> STREAM_CODEC = StreamCodec.of(
        (b,p) -> { b.writeVarInt(p.sessionId); b.writeVarInt(p.firstId); b.writeUUID(p.first); b.writeVarInt(p.secondId);
            b.writeUUID(p.second); b.writeResourceLocation(p.dimension); b.writeFloat(p.advantage); b.writeVarInt(p.ticksRemaining); b.writeVarInt(p.phase); },
        b -> new CombatClashStatePayload(b.readVarInt(), b.readVarInt(), b.readUUID(), b.readVarInt(), b.readUUID(),
            b.readResourceLocation(), b.readFloat(), b.readVarInt(), b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
