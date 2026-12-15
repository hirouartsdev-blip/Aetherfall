package dev.shadowsoffire.apotheosis.affix;

import dev.shadowsoffire.apotheosis.Apotheosis;
import dev.shadowsoffire.apotheosis.Apoth.Components;
import dev.shadowsoffire.apotheosis.affix.ItemAffixes.Builder;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.loot.LootRarity;
import dev.shadowsoffire.apotheosis.loot.RarityRegistry;
import dev.shadowsoffire.apotheosis.tiers.WorldTier;
import dev.shadowsoffire.apothic_attributes.ApothicAttributes;
import dev.shadowsoffire.placebo.reload.DynamicHolder;
import dev.shadowsoffire.placebo.util.CachedObject;
import dev.shadowsoffire.placebo.util.CachedObject.CachedObjectSource;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.HoverEvent.Action;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;

public class AffixHelper {
   public static final ResourceLocation AFFIX_CACHED_OBJECT = Apotheosis.loc("affixes");
   public static final String SOURCE_WEAPON = "apoth.source_weapon";
   public static final float MALICE_LEVEL = 2.0F;
   public static final float FINAL_MALICE_CHANCE = 0.033F;

   public static void applyAffix(ItemStack stack, AffixInstance inst) {
      Builder builder = ((ItemAffixes)stack.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY)).toBuilder();
      builder.put(inst.affix(), inst.level());
      setAffixes(stack, builder.build());
   }

   public static void setAffixes(ItemStack stack, ItemAffixes affixes) {
      stack.set(Components.AFFIXES, affixes);
   }

   public static void setName(ItemStack stack, Component name) {
      stack.set(Components.AFFIX_NAME, name.copy());
   }

   @Nullable
   public static Component getName(ItemStack stack) {
      return (Component)stack.get(Components.AFFIX_NAME);
   }

   @Nullable
   public static Component getModifiedStackName(ItemStack stack, Component currentName) {
      if (stack.has(Components.AFFIX_NAME)) {
         if (FMLEnvironment.dist.isClient()) {
            Component hidden = AffixHelper.ClientAccess.getHiddenAffixName(currentName);
            if (hidden != null) {
               return hidden;
            }
         }

         try {
            Component component = getName(stack);
            TranslatableContents contents = copyContents(component);
            int idx = "misc.apotheosis.affix_name.four".equals(contents.getKey()) ? 2 : 1;
            contents.getArgs()[idx] = currentName;
            MutableComponent ret = MutableComponent.create(contents).withStyle(component.getStyle());

            for (Component sibling : component.getSiblings()) {
               ret.append(sibling);
            }

            return ret;
         } catch (Exception var8) {
            stack.remove(Components.AFFIX_NAME);
         }
      }

      return null;
   }

   public static Map<DynamicHolder<Affix>, AffixInstance> getAffixes(ItemStack stack) {
      return AffixRegistry.INSTANCE.getValues().isEmpty()
         ? Collections.emptyMap()
         : (Map)CachedObjectSource.getOrCreate(
            stack,
            AFFIX_CACHED_OBJECT,
            AffixHelper::getAffixesImpl,
            CachedObject.hashComponents(new DataComponentType[]{Components.AFFIXES, Components.RARITY})
         );
   }

   public static Map<DynamicHolder<Affix>, AffixInstance> getAffixesImpl(ItemStack stack) {
      if (stack.isEmpty()) {
         return Collections.emptyMap();
      } else {
         DynamicHolder<LootRarity> rarity = getRarity(stack);
         if (!rarity.isBound()) {
            return Collections.emptyMap();
         } else {
            Map<DynamicHolder<Affix>, AffixInstance> map = new HashMap<>();
            ItemAffixes affixes = (ItemAffixes)stack.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY);
            if (!affixes.isEmpty()) {
               LootCategory cat = LootCategory.forItem(stack);
               ObjectIterator var5 = affixes.keySet().iterator();

               while (var5.hasNext()) {
                  DynamicHolder<Affix> affix = (DynamicHolder<Affix>)var5.next();
                  if (affix.isBound() && ((Affix)affix.get()).canApplyTo(stack, cat, (LootRarity)rarity.get())) {
                     float lvl = affixes.getLevel(affix);
                     map.put(affix, new AffixInstance(affix, lvl, rarity, stack));
                  }
               }
            }

            return Collections.unmodifiableMap(map);
         }
      }
   }

   public static Stream<AffixInstance> streamAffixes(ItemStack stack) {
      return getAffixes(stack).values().stream().filter(AffixInstance::isValid);
   }

   public static Stream<AffixInstance> streamAffixes(Projectile proj) {
      return getAffixes(proj).values().stream().filter(AffixInstance::isValid);
   }

   public static boolean hasAffixes(ItemStack stack) {
      return !getAffixes(stack).isEmpty();
   }

   public static void setRarity(ItemStack stack, LootRarity rarity) {
      stack.set(Components.RARITY, RarityRegistry.INSTANCE.holder(rarity));
   }

   public static void copyToProjectile(ItemStack stack, Entity entity) {
      ItemAffixes affixes = (ItemAffixes)stack.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY);
      ItemContainerContents gems = (ItemContainerContents)stack.getOrDefault(Components.SOCKETED_GEMS, ItemContainerContents.EMPTY);
      if (!affixes.isEmpty() || gems.nonEmptyStream().findAny().isPresent()) {
         entity.getPersistentData().put("apoth.source_weapon", stack.save(entity.level().registryAccess()));
      }
   }

   public static ItemStack getSourceWeapon(Entity entity) {
      return entity.getPersistentData().contains("apoth.source_weapon")
         ? ItemStack.parseOptional(entity.level().registryAccess(), entity.getPersistentData().getCompound("apoth.source_weapon"))
         : ItemStack.EMPTY;
   }

   public static Map<DynamicHolder<Affix>, AffixInstance> getAffixes(Projectile proj) {
      ItemStack stack = getSourceWeapon(proj);
      return getAffixes(stack);
   }

   public static DynamicHolder<LootRarity> getRarity(ItemStack stack) {
      return (DynamicHolder<LootRarity>)stack.getOrDefault(Components.RARITY, RarityRegistry.INSTANCE.emptyHolder());
   }

   public static Collection<DynamicHolder<Affix>> byType(AffixType type) {
      return AffixRegistry.INSTANCE.getTypeMap().get(type);
   }

   public static boolean canApplyMalice(ItemStack stack) {
      return canApplyMalice(getMaliceTargets(stack));
   }

   public static boolean isExtremelyMalicious(ItemStack stack) {
      return isExtremelyMalicious(getMaliceTargets(stack));
   }

   private static boolean canApplyMalice(List<AffixInstance> targets) {
      return targets.size() >= 2 && !isExtremelyMalicious(targets);
   }

   private static boolean isExtremelyMalicious(List<AffixInstance> targets) {
      return !targets.isEmpty() && targets.stream().allMatch(i -> i.level() >= 2.0F);
   }

   private static List<AffixInstance> getMaliceTargets(ItemStack stack) {
      List<AffixInstance> list = new ArrayList<>(getAffixes(stack).values());
      list.removeIf(i -> !i.isValid() || i.isLevelIndependent());
      return list;
   }

   public static void applyMalice(Player player, ItemStack stack) {
      List<AffixInstance> afxList = getMaliceTargets(stack);
      if (canApplyMalice(afxList)) {
         int seed = player.getPersistentData().getInt("apoth_reforge_seed");
         RandomSource rand = new SingleThreadedRandomSource((long)seed);
         Builder builder = ((ItemAffixes)stack.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY)).toBuilder();
         AffixInstance reset = null;
         List<AffixInstance> upgradable = afxList.stream().filter(i -> i.level() < 2.0F).toList();
         AffixInstance buffed;
         if (upgradable.size() == 1) {
            buffed = upgradable.getFirst();
            if (rand.nextFloat() >= 0.033F) {
               List<AffixInstance> others = new ArrayList<>(afxList);
               others.remove(buffed);
               reset = others.get(rand.nextInt(others.size()));
            }
         } else {
            int size = afxList.size();
            int firstIndex = rand.nextInt(size);

            int secondIndex;
            do {
               secondIndex = rand.nextInt(size);
            } while (secondIndex == firstIndex);

            buffed = afxList.get(firstIndex);
            reset = afxList.get(secondIndex);
         }

         builder.upgrade(buffed.affix(), 2.0F);
         if (reset != null) {
            builder.put(reset.affix(), 0.0F);
         }

         setAffixes(stack, builder.build());
         stack.set(Components.TOUCHED_BY_MALICE, (Integer)stack.getOrDefault(Components.TOUCHED_BY_MALICE, 0) + 1);
         player.getPersistentData().putInt("apoth_reforge_seed", player.getRandom().nextInt());
         AttributeTooltipContext ctx = AttributeTooltipContext.of(player, TooltipContext.of(player.level()), ApothicAttributes.getTooltipFlag());
         AffixInstance buff = new AffixInstance(buffed.affix(), 2.0F, getRarity(stack), stack);
         MutableComponent buffedName = Component.translatable("[%s]", new Object[]{buff.getName(true)});
         buffedName.setStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW).withHoverEvent(new HoverEvent(Action.SHOW_TEXT, buff.getAugmentingText(ctx))));
         Component msg;
         if (reset == null) {
            msg = Apotheosis.lang("text", "malice_notice_final", new Object[]{buffedName});
         } else {
            MutableComponent removedName = Component.translatable("[%s]", new Object[]{reset.getName(true)});
            removedName.setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withHoverEvent(new HoverEvent(Action.SHOW_TEXT, reset.getAugmentingText(ctx))));
            msg = Apotheosis.lang("text", "malice_notice", new Object[]{buffedName, removedName});
         }

         player.sendSystemMessage(msg);
      }
   }

   public static void applySupremacy(ItemStack stack) {
      ItemAffixes affixes = (ItemAffixes)stack.getOrDefault(Components.AFFIXES, ItemAffixes.EMPTY);
      if (!affixes.isEmpty()) {
         Builder builder = affixes.toBuilder();

         for (DynamicHolder<Affix> affix : new ArrayList(affixes.keySet())) {
            builder.upgrade(affix, 1.5F);
         }

         setAffixes(stack, builder.build());
      }
   }

   private static TranslatableContents copyContents(Component comp) {
      TranslatableContents tContents = (TranslatableContents)comp.getContents();
      Object[] args = tContents.getArgs();
      Object[] clone = Arrays.copyOf(args, args.length);
      return new TranslatableContents(tContents.getKey(), tContents.getFallback(), clone);
   }

   private static class ClientAccess {
      @Nullable
      private static Component getHiddenAffixName(Component currentName) {
         LocalPlayer player = Minecraft.getInstance().player;
         return player != null && WorldTier.isTutorialActive(player) ? Apotheosis.lang("text", "unidentified", new Object[]{currentName}) : null;
      }
   }
}
