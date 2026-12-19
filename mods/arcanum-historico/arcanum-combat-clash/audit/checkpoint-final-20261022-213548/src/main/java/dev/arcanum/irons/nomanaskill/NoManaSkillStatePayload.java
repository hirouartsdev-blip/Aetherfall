package dev.arcanum.irons.nomanaskill;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Only the server can supply birth eligibility and the XP exchange multiplier. */
public record NoManaSkillStatePayload(boolean hasMana, double pointMultiplier, double roundingCredit,
                                     double damageBonus, double speedBonus)
        implements CustomPacketPayload {
    public static final Type<NoManaSkillStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "no_mana_skill_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NoManaSkillStatePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBoolean(payload.hasMana);
                buffer.writeDouble(payload.pointMultiplier);
                buffer.writeDouble(payload.roundingCredit);
                buffer.writeDouble(payload.damageBonus);
                buffer.writeDouble(payload.speedBonus);
            }, buffer -> new NoManaSkillStatePayload(buffer.readBoolean(), buffer.readDouble(), buffer.readDouble(),
                    buffer.readDouble(), buffer.readDouble()));

    public NoManaSkillStatePayload {
        if (!Double.isFinite(pointMultiplier) || pointMultiplier < 1 || !Double.isFinite(roundingCredit)
                || roundingCredit < 0 || roundingCredit >= 1 || !Double.isFinite(damageBonus) || damageBonus < 0
                || !Double.isFinite(speedBonus) || speedBonus < 0) throw new IllegalArgumentException("Invalid skill birth state");
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
