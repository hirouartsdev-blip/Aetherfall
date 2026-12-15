package io.redspace.ironsjewelry.loot;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.redspace.ironsjewelry.core.data.PatternDefinition;
import io.redspace.ironsjewelry.core.data.StoredPatternData;
import io.redspace.ironsjewelry.registry.LootRegistry;
import io.redspace.ironsjewelry.registry.IronsJewelryRegistries.Keys;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;

public record SetHeldPatternLootFunction(HolderSet<PatternDefinition> patternSource) implements LootItemFunction {
   public static MapCodec<SetHeldPatternLootFunction> CODEC = RecordCodecBuilder.mapCodec(
      builder -> builder.group(
               RegistryCodecs.homogeneousList(Keys.PATTERN_REGISTRY_KEY).fieldOf("patterns").forGetter(SetHeldPatternLootFunction::patternSource)
            )
            .apply(builder, SetHeldPatternLootFunction::new)
   );

   public LootItemFunctionType<? extends LootItemFunction> getType() {
      return (LootItemFunctionType<? extends LootItemFunction>)LootRegistry.SET_HELD_PATTERN.get();
   }

   public ItemStack apply(ItemStack stack, LootContext lootContext) {
      this.patternSource.getRandomElement(lootContext.getRandom()).ifPresent(pattern -> StoredPatternData.set(stack, pattern));
      return stack;
   }
}
