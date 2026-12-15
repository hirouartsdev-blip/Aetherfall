package dev.arcanum.irons.manacolor.particles;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.ResourceLocation;

/** Original particle event plus its authoritative caster color; geometry and native options are unchanged. */
public record SpellManaParticlePayload(ResourceLocation dimension, ManaCastColor color,
                                       ClientboundLevelParticlesPacket particles) implements CustomPacketPayload {
    public static final Type<SpellManaParticlePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "spell_mana_particles"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellManaParticlePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeResourceLocation(payload.dimension());
                buffer.writeUUID(payload.color().casterId());
                buffer.writeInt(payload.color().rgb());
                ClientboundLevelParticlesPacket.STREAM_CODEC.encode(buffer, payload.particles());
            }, buffer -> new SpellManaParticlePayload(buffer.readResourceLocation(),
                    new ManaCastColor(buffer.readUUID(), buffer.readInt()), ClientboundLevelParticlesPacket.STREAM_CODEC.decode(buffer)));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
