package io.redspace.ironsjewelry.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.redspace.ironsjewelry.core.data.JewelryData;
import io.redspace.ironsjewelry.core.data.JewelryType;
import io.redspace.ironsjewelry.core.data.MaterialDefinition;
import io.redspace.ironsjewelry.core.data.PartDefinition;
import io.redspace.ironsjewelry.core.data.PartIngredient;
import io.redspace.ironsjewelry.core.data.PatternDefinition;
import io.redspace.ironsjewelry.registry.IronsJewelryRegistries;
import io.redspace.ironsjewelry.registry.LootRegistry;
import io.redspace.ironsjewelry.registry.IronsJewelryRegistries.Keys;
import io.redspace.ironsjewelry.utils.JewelryModTags;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.HolderSet.Direct;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import org.jetbrains.annotations.NotNull;

public record GenerateJewelryLootFunction(
   HolderSet<PatternDefinition> patternSource, Optional<Map<TagKey<MaterialDefinition>, HolderSet<MaterialDefinition>>> materialFilter
) implements LootItemFunction {
   public static MapCodec<GenerateJewelryLootFunction> CODEC = RecordCodecBuilder.mapCodec(
      builder -> builder.group(
               RegistryCodecs.homogeneousList(Keys.PATTERN_REGISTRY_KEY).fieldOf("patterns").forGetter(GenerateJewelryLootFunction::patternSource),
               Codec.unboundedMap(TagKey.codec(Keys.MATERIAL_REGISTRY_KEY), RegistryCodecs.homogeneousList(Keys.MATERIAL_REGISTRY_KEY))
                  .optionalFieldOf("materials")
                  .forGetter(GenerateJewelryLootFunction::materialFilter)
            )
            .apply(builder, GenerateJewelryLootFunction::new)
   );

   @NotNull
   public LootItemFunctionType<? extends LootItemFunction> getType() {
      return (LootItemFunctionType<? extends LootItemFunction>)LootRegistry.GENERATE_JEWELRY.get();
   }

   public ItemStack apply(ItemStack stack, LootContext lootContext) {
      TreeMap<Integer, Holder<PatternDefinition>> weightedPatterns = new TreeMap<>();
      Optional<JewelryType> typeOpt = IronsJewelryRegistries.JEWELRY_TYPE_REGISTRY
         .stream()
         .filter(jewelryType -> ((Item)jewelryType.item().value()).equals(stack.getItem()))
         .findFirst();
      if (typeOpt.isEmpty()) {
         return ItemStack.EMPTY;
      } else {
         int total = 0;

         for (int i = 0; i < this.patternSource.size(); i++) {
            Holder<PatternDefinition> pattern = this.patternSource.get(i);
            if (((PatternDefinition)pattern.value()).jewelryType().equals(typeOpt.get())) {
               weightedPatterns.put(total, pattern);
               total += (int)(100.0 / (1.0 + ((PatternDefinition)pattern.value()).qualityMultiplier()));
            }
         }

         if (!weightedPatterns.isEmpty()) {
            Holder<PatternDefinition> pattern = weightedPatterns.lowerEntry(lootContext.getRandom().nextInt(total) + 1).getValue();
            HashMap<Holder<PartDefinition>, Holder<MaterialDefinition>> materials = new HashMap<>();
            Registry<MaterialDefinition> registry = IronsJewelryRegistries.materialRegistry(lootContext.getLevel().registryAccess());
            List<Reference<MaterialDefinition>> allMaterials = registry.holders()
               .filter(
                  material -> !((MaterialDefinition)material.value()).isIngredientEmpty()
                        && (!material.is(JewelryModTags.JEWELRY_LOOT_MATERIAL_BLACKLIST) || !this.materialFilter.isEmpty())
               )
               .toList();

            for (PartIngredient part : ((PatternDefinition)pattern.value()).partTemplate()) {
               List<Reference<MaterialDefinition>> applicableMaterials = allMaterials.stream()
                  .filter(material -> ((PartDefinition)part.part().value()).canUseMaterial(material) && this.matchesMaterialFilter(material))
                  .toList();
               if (!applicableMaterials.isEmpty()) {
                  materials.put(part.part(), getRandomWeightedMaterial(applicableMaterials, lootContext.getRandom()));
               }
            }

            JewelryData jewelryData = new JewelryData(pattern, materials);
            if (jewelryData.isValid()) {
               JewelryData.set(stack, jewelryData);
               return stack;
            }
         }

         return ItemStack.EMPTY;
      }
   }

   private boolean matchesMaterialFilter(Holder<MaterialDefinition> materialHolder) {
      return this.materialFilter.isEmpty()
         || this.materialFilter
            .get()
            .entrySet()
            .stream()
            .filter(entry -> materialHolder.is(entry.getKey()))
            .allMatch(entry -> entry.getValue().contains(materialHolder));
   }

   private static Holder<MaterialDefinition> getRandomWeightedMaterial(
      List<? extends Holder<MaterialDefinition>> applicableMaterials, RandomSource randomSource
   ) {
      TreeMap<Integer, Holder<MaterialDefinition>> weightedMaterials = new TreeMap<>();
      int total = 0;

      for (Holder<MaterialDefinition> material : applicableMaterials) {
         weightedMaterials.put(total, material);
         total += (int)(100.0 / (1.0 + ((MaterialDefinition)material.value()).quality()));
      }

      return weightedMaterials.lowerEntry(randomSource.nextInt(total) + 1).getValue();
   }

   public static class Builder implements net.minecraft.world.level.storage.loot.functions.LootItemFunction.Builder {
      List<Holder<PatternDefinition>> patterns = new ArrayList<>();
      Map<TagKey<MaterialDefinition>, HolderSet<MaterialDefinition>> materials = new HashMap<>();
      HolderSet<PatternDefinition> holderSet = null;

      public GenerateJewelryLootFunction.Builder withMaterial(TagKey<MaterialDefinition> tag, HolderSet<MaterialDefinition> materials) {
         this.materials.put(tag, materials);
         return this;
      }

      public GenerateJewelryLootFunction.Builder withPatterns(HolderSet<PatternDefinition> patterns) {
         this.holderSet = patterns;
         return this;
      }

      public GenerateJewelryLootFunction.Builder withPattern(Holder<PatternDefinition> pattern) {
         this.patterns.add(pattern);
         return this;
      }

      public LootItemFunction build() {
         Optional<Map<TagKey<MaterialDefinition>, HolderSet<MaterialDefinition>>> materialOpt = this.materials.isEmpty()
            ? Optional.empty()
            : Optional.of(this.materials);
         return this.holderSet != null
            ? new GenerateJewelryLootFunction(this.holderSet, materialOpt)
            : new GenerateJewelryLootFunction(new Direct(this.patterns), materialOpt);
      }
   }
}
