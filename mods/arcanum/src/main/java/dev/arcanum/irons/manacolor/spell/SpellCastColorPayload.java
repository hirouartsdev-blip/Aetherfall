package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.Objects;

/** Authoritative caster snapshot arrives before Iron's native client cast callback packet. */
public record SpellCastColorPayload(ResourceLocation dimension, ResourceLocation spell,
                                    ManaCastColor color) implements CustomPacketPayload {
    public static final Type<SpellCastColorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "spell_cast_color"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellCastColorPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeResourceLocation(payload.dimension);
                buffer.writeResourceLocation(payload.spell);
                buffer.writeUUID(payload.color.casterId());
                buffer.writeInt(payload.color.rgb());
            }, buffer -> new SpellCastColorPayload(buffer.readResourceLocation(), buffer.readResourceLocation(),
                    new ManaCastColor(buffer.readUUID(), buffer.readInt())));
    public SpellCastColorPayload { Objects.requireNonNull(dimension); Objects.requireNonNull(spell); Objects.requireNonNull(color); }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
