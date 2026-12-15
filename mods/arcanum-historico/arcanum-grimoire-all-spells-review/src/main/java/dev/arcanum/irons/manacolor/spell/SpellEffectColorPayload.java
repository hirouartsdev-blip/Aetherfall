package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import java.util.Objects;
import java.util.UUID;

/** Tracking metadata carries dimension and UUID to reject stale/reused entity IDs. */
public record SpellEffectColorPayload(ResourceLocation dimension, int entityId, UUID entityUuid,
                                      ManaCastColor color) implements CustomPacketPayload {
    public static final Type<SpellEffectColorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "spell_effect_color"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellEffectColorPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeResourceLocation(payload.dimension);
                buffer.writeVarInt(payload.entityId);
                buffer.writeUUID(payload.entityUuid);
                buffer.writeUUID(payload.color.casterId());
                buffer.writeInt(payload.color.rgb());
            }, buffer -> new SpellEffectColorPayload(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readUUID(),
                    new ManaCastColor(buffer.readUUID(), buffer.readInt())));
    public SpellEffectColorPayload { Objects.requireNonNull(dimension); Objects.requireNonNull(entityUuid); Objects.requireNonNull(color); }
    public static SpellEffectColorPayload of(Entity entity, ManaCastColor color) {
        return new SpellEffectColorPayload(entity.level().dimension().location(), entity.getId(), entity.getUUID(), color);
    }
    /** Ordered after the native spawn bundle; an obsolete/mismatched entity is never recolored. */
    public boolean apply(Level world) {
        if (!world.dimension().location().equals(dimension)) return false;
        Entity entity = world.getEntity(entityId);
        if (entity == null || !entity.getUUID().equals(entityUuid) || !SpellEffectColors.mayCarrySnapshot(entity)
                || !SpellEffectColors.matchesVanillaOwner(entity, color)
                || entity instanceof dev.arcanum.irons.manacolor.ManaCastColorCarrier
                || !(entity instanceof SpellEffectColorCarrier carrier)) return false;
        carrier.arcanum$setSpellEffectColor(color);
        return true;
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
