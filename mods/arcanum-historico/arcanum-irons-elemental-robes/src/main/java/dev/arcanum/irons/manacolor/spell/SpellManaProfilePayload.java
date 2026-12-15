package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.Objects;

/** Viewer-independent server profile cache for custom addon render payloads with only caster IDs. */
public record SpellManaProfilePayload(ManaCastColor color) implements CustomPacketPayload {
    public static final Type<SpellManaProfilePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "spell_mana_profile"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellManaProfilePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> { buffer.writeUUID(payload.color.casterId()); buffer.writeInt(payload.color.rgb()); },
            buffer -> new SpellManaProfilePayload(new ManaCastColor(buffer.readUUID(), buffer.readInt())));
    public SpellManaProfilePayload { Objects.requireNonNull(color); }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
