package dev.arcanum.irons.manacolor.spell.buff;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.HashMap;
import java.util.Map;

public final class SpellBuffColors {
    private static final String CHAIN = "arcanum:buff_color_chain";
    public static void markApplication(LivingEntity target, MobEffectInstance instance) {
        var carrier = (SpellBuffColorCarrier) instance;
        if (target.level().isClientSide) {
            ManaCastColor color = ((SpellBuffTargetColors) target).arcanum$getBuffSnapshots().get(id(instance));
            if (color != null) carrier.arcanum$setBuffColor(color);
        } else if (carrier.arcanum$getBuffColor().isEmpty())
            SpellManaColorContext.current().ifPresent(carrier::arcanum$setBuffColor);
    }
    public static ResourceLocation id(MobEffectInstance instance) { return BuiltInRegistries.MOB_EFFECT.getKey(instance.getEffect().value()); }
    public static Map<ResourceLocation, ManaCastColor> snapshots(LivingEntity target) {
        Map<ResourceLocation, ManaCastColor> colors = new HashMap<>();
        for (MobEffectInstance effect : target.getActiveEffects())
            ((SpellBuffColorCarrier) effect).arcanum$getBuffColor().ifPresent(color -> colors.put(id(effect), color));
        return Map.copyOf(colors);
    }
    /** Runs after native effect packets; vanilla body/attribute synchronization is untouched. */
    public static void synchronizeIfChanged(LivingEntity target) {
        if (target.level().isClientSide) return;
        var carrier = (SpellBuffTargetColors) target;
        Map<ResourceLocation, ManaCastColor> colors = snapshots(target);
        if (colors.equals(carrier.arcanum$getBuffSnapshots())) return;
        carrier.arcanum$setBuffSnapshots(colors);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, SpellBuffColorPayload.of(target, colors));
    }
    public static void writeChain(MobEffectInstance instance, CompoundTag tag) {
        ListTag colors = new ListTag();
        for (int depth = 0; instance != null && depth < 64; depth++) {
            var carrier = (SpellBuffColorCarrier) instance;
            if (carrier.arcanum$getBuffColor().isPresent()) {
                ManaCastColor color = carrier.arcanum$getBuffColor().get();
                CompoundTag entry = new CompoundTag();
                entry.putInt("depth", depth); entry.putUUID("caster", color.casterId()); entry.putInt("rgb", color.rgb());
                colors.add(entry);
            }
            instance = carrier.arcanum$getHiddenManaEffect();
        }
        if (!colors.isEmpty()) tag.put(CHAIN, colors);
    }
    public static void readChain(MobEffectInstance instance, CompoundTag tag) {
        ListTag entries = tag.getList(CHAIN, Tag.TAG_COMPOUND);
        for (int depth = 0; instance != null && depth < 64; depth++) {
            var carrier = (SpellBuffColorCarrier) instance;
            carrier.arcanum$setBuffColor(null);
            for (int index = 0; index < entries.size() && index < 64; index++) {
                CompoundTag entry = entries.getCompound(index);
                if (entry.getInt("depth") != depth || !entry.hasUUID("caster") || !entry.contains("rgb", Tag.TAG_INT)) continue;
                try { carrier.arcanum$setBuffColor(new ManaCastColor(entry.getUUID("caster"), entry.getInt("rgb"))); }
                catch (IllegalArgumentException invalidColor) { /* Invalid old snapshots remain native. */ }
                break;
            }
            instance = carrier.arcanum$getHiddenManaEffect();
        }
    }
    private SpellBuffColors() { }
}
