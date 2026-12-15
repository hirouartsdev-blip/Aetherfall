package dev.arcanum.irons.manacolor.spell.buff;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Full per-target effect map; UUID/dimension validation prevents stale IDs from coloring another target. */
public record SpellBuffColorPayload(ResourceLocation dimension, int targetId, UUID targetUuid,
                                    Map<ResourceLocation, ManaCastColor> colors) implements CustomPacketPayload {
    public static final Type<SpellBuffColorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "spell_buff_colors"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellBuffColorPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeResourceLocation(payload.dimension); buffer.writeVarInt(payload.targetId); buffer.writeUUID(payload.targetUuid);
                buffer.writeVarInt(payload.colors.size());
                payload.colors.forEach((id, color) -> { buffer.writeResourceLocation(id); buffer.writeUUID(color.casterId()); buffer.writeInt(color.rgb()); });
            }, buffer -> {
                ResourceLocation dimension = buffer.readResourceLocation(); int target = buffer.readVarInt(); UUID uuid = buffer.readUUID();
                int count = buffer.readVarInt();
                if (count < 0 || count > 64) throw new io.netty.handler.codec.DecoderException("Invalid buff color count");
                Map<ResourceLocation, ManaCastColor> colors = new HashMap<>();
                for (int index = 0; index < count; index++) colors.put(buffer.readResourceLocation(), new ManaCastColor(buffer.readUUID(), buffer.readInt()));
                return new SpellBuffColorPayload(dimension, target, uuid, colors);
            });
    public SpellBuffColorPayload { Objects.requireNonNull(dimension); Objects.requireNonNull(targetUuid); colors = Map.copyOf(colors); }
    public static SpellBuffColorPayload of(LivingEntity target, Map<ResourceLocation, ManaCastColor> colors) {
        return new SpellBuffColorPayload(target.level().dimension().location(), target.getId(), target.getUUID(), colors);
    }
    public boolean apply(Level world) {
        if (!world.dimension().location().equals(dimension) || !(world.getEntity(targetId) instanceof LivingEntity target)
                || !target.getUUID().equals(targetUuid)) return false;
        ((SpellBuffTargetColors) target).arcanum$setBuffSnapshots(colors);
        for (var effect : target.getActiveEffects()) ((SpellBuffColorCarrier) effect).arcanum$setBuffColor(colors.get(SpellBuffColors.id(effect)));
        return true;
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
