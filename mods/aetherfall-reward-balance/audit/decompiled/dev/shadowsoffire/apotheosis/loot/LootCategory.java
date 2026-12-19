package dev.shadowsoffire.apotheosis.loot;

import com.google.common.base.Preconditions;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import dev.shadowsoffire.apotheosis.Apoth$LootCategories;
import dev.shadowsoffire.apotheosis.Apotheosis;
import dev.shadowsoffire.apotheosis.Apoth.BuiltInRegs;
import dev.shadowsoffire.apotheosis.Apoth.DataMaps;
import dev.shadowsoffire.apothic_attributes.modifiers.EntitySlotGroup;
import dev.shadowsoffire.placebo.codec.PlaceboCodecs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.ResourceLocationException;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.callback.BakeCallback;
import org.jetbrains.annotations.ApiStatus.Internal;

public final class LootCategory {
   public static final Codec<LootCategory> CODEC = Codec.lazyInitialized(() -> legacyResolverCodec());
   public static final Codec<LootCategory> OPTIONAL_CODEC = Codec.lazyInitialized(() -> BuiltInRegs.LOOT_CATEGORY.byNameCodec());
   public static final Codec<Set<LootCategory>> SET_CODEC = PlaceboCodecs.setOf(CODEC);
   public static final StreamCodec<RegistryFriendlyByteBuf, LootCategory> STREAM_CODEC = ByteBufCodecs.registry(BuiltInRegs.LOOT_CATEGORY.key());
   private static List<LootCategory> sortedCategories = new ArrayList<>();
   private final Predicate<ItemStack> validator;
   private final EntitySlotGroup slots;
   private final int priority;
   @Nullable
   private String descId;

   public LootCategory(Predicate<ItemStack> validator, EntitySlotGroup slots, int priority) {
      this.validator = (Predicate<ItemStack>)Preconditions.checkNotNull(validator);
      this.slots = (EntitySlotGroup)Preconditions.checkNotNull(slots);
      this.priority = priority;
   }

   public LootCategory(Predicate<ItemStack> validator, EntitySlotGroup slots) {
      this(validator, slots, 1000);
   }

   public String getDescId() {
      return this.getOrCreateDescriptionId();
   }

   public String getDescIdPlural() {
      return this.getDescId() + ".plural";
   }

   public ResourceLocation getKey() {
      return BuiltInRegs.LOOT_CATEGORY.getKey(this);
   }

   public int priority() {
      return this.priority;
   }

   public EntitySlotGroup getSlots() {
      return this.slots;
   }

   public boolean isValid(ItemStack stack) {
      return this.validator.test(stack);
   }

   @Deprecated(
      forRemoval = true
   )
   public boolean isArmor() {
      return this == Apoth$LootCategories.HELMET
         || this == Apoth$LootCategories.CHESTPLATE
         || this == Apoth$LootCategories.LEGGINGS
         || this == Apoth$LootCategories.BOOTS;
   }

   @Deprecated(
      forRemoval = true
   )
   public boolean isBreaker() {
      return this == Apoth$LootCategories.BREAKER;
   }

   @Deprecated(
      forRemoval = true
   )
   public boolean isRanged() {
      return this == Apoth$LootCategories.BOW || this == Apoth$LootCategories.TRIDENT;
   }

   @Deprecated(
      forRemoval = true
   )
   public boolean isDefensive() {
      return this.isArmor() || this == Apoth$LootCategories.SHIELD;
   }

   @Deprecated(
      forRemoval = true
   )
   public boolean isMelee() {
      return this == Apoth$LootCategories.MELEE_WEAPON || this == Apoth$LootCategories.TRIDENT;
   }

   @Deprecated(
      forRemoval = true
   )
   public boolean isMeleeOrShield() {
      return this.isMelee() || this == Apoth$LootCategories.SHIELD;
   }

   public boolean isNone() {
      return this == Apoth$LootCategories.NONE;
   }

   @Override
   public String toString() {
      return String.format("LootCategory[%s]", this.getKey());
   }

   protected String getOrCreateDescriptionId() {
      if (this.descId == null) {
         this.descId = Util.makeDescriptionId("loot_category", this.getKey());
      }

      return this.descId;
   }

   public static <T> MapCodec<Map<LootCategory, T>> mapCodec(Codec<T> codec) {
      return Codec.simpleMap(CODEC, codec, BuiltInRegs.LOOT_CATEGORY::keys);
   }

   public static LootCategory forItem(ItemStack stack) {
      if (sortedCategories.isEmpty()) {
         throw new UnsupportedOperationException("Attempted to resolve the loot category for an item before loot categories were registered!");
      } else if (stack.isEmpty()) {
         return Apoth$LootCategories.NONE;
      } else {
         LootCategory override = (LootCategory)BuiltInRegistries.ITEM.getData(DataMaps.LOOT_CATEGORY_OVERRIDES, stack.getItemHolder().getKey());
         if (override != null) {
            return override;
         } else {
            for (LootCategory c : sortedCategories) {
               if (c.isValid(stack)) {
                  return c;
               }
            }

            return Apoth$LootCategories.NONE;
         }
      }
   }

   @Deprecated(
      forRemoval = true
   )
   private static Codec<LootCategory> legacyResolverCodec() {
      return Codec.either(Codec.stringResolver(ResourceLocation::getPath, LootCategory::readLocWithApothNamespace), ResourceLocation.CODEC)
         .xmap(Either::unwrap, Either::right)
         .xmap(BuiltInRegs.LOOT_CATEGORY::get, BuiltInRegs.LOOT_CATEGORY::getKey)
         .validate(cat -> cat == Apoth$LootCategories.NONE ? DataResult.error(() -> "Loot Category must not be apotheosis:none") : DataResult.success(cat));
   }

   @Nullable
   private static ResourceLocation readLocWithApothNamespace(String path) {
      try {
         return path.contains(":") ? ResourceLocation.parse(path) : Apotheosis.loc(path);
      } catch (ResourceLocationException var2) {
         return null;
      }
   }

   @Internal
   public static class Inner {
      public static BakeCallback<LootCategory> rebuildSortedValueList() {
         return registry -> {
            ArrayList<LootCategory> list = new ArrayList<>();

            for (LootCategory cat : registry) {
               list.add(cat);
            }

            Collections.sort(list, Comparator.comparing(LootCategory::priority));
            LootCategory.sortedCategories = list;
         };
      }
   }
}
