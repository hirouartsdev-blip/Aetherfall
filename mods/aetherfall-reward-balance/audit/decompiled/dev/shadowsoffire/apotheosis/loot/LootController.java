package dev.shadowsoffire.apotheosis.loot;

import dev.shadowsoffire.apotheosis.Apoth.Components;
import dev.shadowsoffire.apotheosis.affix.Affix;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.affix.AffixType;
import dev.shadowsoffire.apotheosis.affix.ItemAffixes;
import dev.shadowsoffire.apotheosis.tiers.GenContext;
import dev.shadowsoffire.apotheosis.tiers.WorldTier;
import dev.shadowsoffire.placebo.reload.DynamicHolder;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.random.WeightedEntry.Wrapper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class LootController {
   static Random jRand = new Random();

   public static ItemStack createLootItem(ItemStack stack, LootRarity rarity, GenContext ctx) {
      LootCategory cat = LootCategory.forItem(stack);
      return cat.isNone() ? stack : createLootItem(stack, cat, rarity, ctx);
   }

   public static ItemStack createLootItem(ItemStack stack, LootCategory cat, LootRarity rarity, GenContext ctx) {
      stack.set(Components.AFFIXES, ItemAffixes.EMPTY);
      AffixHelper.setRarity(stack, rarity);

      for (LootRule rule : rarity.getRules(cat)) {
         rule.execute(stack, rarity, ctx);
      }

      ItemAffixes loaded = (ItemAffixes)stack.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY);
      if (loaded.size() == 0) {
         return stack;
      } else {
         List<Affix> nameList = new ArrayList<>(loaded.size());
         ObjectIterator key = loaded.keySet().iterator();

         while (key.hasNext()) {
            DynamicHolder<Affix> a = (DynamicHolder<Affix>)key.next();
            nameList.add((Affix)a.get());
         }

         jRand.setSeed(ctx.rand().nextLong());
         Collections.shuffle(nameList, jRand);
         String keyx = nameList.size() > 1 ? "misc.apotheosis.affix_name.three" : "misc.apotheosis.affix_name.two";
         MutableComponent name = Component.translatable(
               keyx, new Object[]{nameList.get(0).getName(true), "", nameList.size() > 1 ? nameList.get(1).getName(false) : ""}
            )
            .withStyle(Style.EMPTY.withColor(rarity.color()).withItalic(false));
         AffixHelper.setName(stack, name);
         stack.remove(Components.TOUCHED_BY_MALICE);
         return stack;
      }
   }

   public static ItemStack createRandomLootItem(GenContext ctx, @Nullable LootRarity rarity) {
      AffixLootEntry entry = AffixLootRegistry.INSTANCE.getRandomItem(ctx);
      if (entry == null) {
         return ItemStack.EMPTY;
      } else {
         if (rarity == null) {
            rarity = LootRarity.random(ctx, entry.rarities());
         }

         return createLootItem(entry.stack(), entry.getType(), rarity, ctx);
      }
   }

   public static Stream<DynamicHolder<Affix>> getAvailableAffixes(ItemStack stack, LootRarity rarity, AffixType type) {
      LootCategory cat = LootCategory.forItem(stack);
      ItemAffixes current = (ItemAffixes)stack.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY);
      return AffixHelper.byType(type)
         .stream()
         .filter(a -> ((Affix)a.get()).canApplyTo(stack, cat, rarity))
         .filter(a -> ((Affix)a.get()).isCompatibleWith(current));
   }

   public static Stream<DynamicHolder<Affix>> getAlternativeAffixes(Player player, ItemStack stack, LootRarity rarity, DynamicHolder<Affix> affix) {
      ItemStack copy = stack.copy();
      ItemAffixes fixed = ((ItemAffixes)copy.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY)).toBuilder().remove(affix).build();
      copy.set(Components.AFFIXES, fixed);
      return getAvailableAffixes(copy, rarity, ((Affix)affix.get()).definition().type()).filter(a -> !a.equals(affix)).filter(hasPositiveWeight(player));
   }

   public static List<Wrapper<Affix>> getWeightedAffixes(ItemStack stack, LootRarity rarity, AffixType type, GenContext ctx) {
      return getAvailableAffixes(stack, rarity, type).map(a -> ((Affix)a.get()).wrap(ctx.tier(), ctx.luck())).toList();
   }

   public static ItemStack createAffixItemFromPools(Set<DynamicHolder<LootRarity>> rarities, Set<DynamicHolder<AffixLootEntry>> entries, GenContext gCtx) {
      ItemStack stack;
      if (entries.isEmpty()) {
         LootRarity selectedRarity = LootRarity.randomFromHolders(gCtx, rarities);
         stack = createRandomLootItem(gCtx, selectedRarity);
      } else {
         Set<AffixLootEntry> resolved = entries.stream().filter(DynamicHolder::isBound).<AffixLootEntry>map(DynamicHolder::get).collect(Collectors.toSet());
         AffixLootEntry entry = (AffixLootEntry)AffixLootRegistry.INSTANCE.getRandomItem(gCtx, new Predicate[]{resolved::contains});
         if (entry == null) {
            return ItemStack.EMPTY;
         }

         LootRarity rarity;
         if (rarities.isEmpty()) {
            rarity = LootRarity.random(gCtx, entry.rarities());
         } else {
            rarity = LootRarity.randomFromHolders(gCtx, rarities);
         }

         stack = createLootItem(entry.stack(), rarity, gCtx);
      }

      return stack;
   }

   private static Predicate<DynamicHolder<Affix>> hasPositiveWeight(Player player) {
      WorldTier tier = WorldTier.getTier(player);
      float luck = player.getLuck();
      return a -> ((Affix)a.get()).weights().getWeight(tier, luck) > 0;
   }
}
