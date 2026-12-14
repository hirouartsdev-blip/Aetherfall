package com.chronomancy.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

public class ReplaceWithChanceModifier extends LootModifier {
   public static final MapCodec<ReplaceWithChanceModifier> CODEC = RecordCodecBuilder.mapCodec(
      inst -> codecStart(inst)
            .and(BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(m -> m.item))
            .and(Codec.floatRange(0.0F, 1.0F).fieldOf("chance").forGetter(m -> m.chance))
            .apply(inst, ReplaceWithChanceModifier::new)
   );
   private final Item item;
   private final float chance;

   public ReplaceWithChanceModifier(LootItemCondition[] conditions, Item item, float chance) {
      super(conditions);
      this.item = item;
      this.chance = chance;
   }

   protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
      if (context.getRandom().nextFloat() < this.chance) {
         generatedLoot.clear();
         generatedLoot.add(new ItemStack(this.item));
      }

      return generatedLoot;
   }

   public MapCodec<? extends IGlobalLootModifier> codec() {
      return CODEC;
   }
}
