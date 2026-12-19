package dev.arcanum.irons.combatclash;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** No client target, pressure, victory, damage, or elapsed-time fields. */
public record CombatClashPulsePayload(int sessionId, int sequence) implements CustomPacketPayload {
    public static final Type<CombatClashPulsePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "combat_clash_pulse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CombatClashPulsePayload> STREAM_CODEC = StreamCodec.of(
        (b,p) -> { b.writeVarInt(p.sessionId); b.writeVarInt(p.sequence); }, b -> new CombatClashPulsePayload(b.readVarInt(), b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
