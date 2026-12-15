package io.ejekta.bountiful.bounty.types.builtin

import io.ejekta.bountiful.bounty.types.IBountyObjective
import io.ejekta.bountiful.bounty.types.Progress
import io.ejekta.bountiful.bounty.types.IBountyObjective.DefaultImpls
import io.ejekta.bountiful.components.BountyDataEntry
import io.ejekta.bountiful.data.PoolEntry
import io.ejekta.bountiful.util.ExtMiscKt
import io.ejekta.kambrik.ext.ExtInventoryKt
import java.util.Map.Entry
import kotlin.jvm.internal.SourceDebugExtension
import net.minecraft.ChatFormatting
import net.minecraft.core.NonNullList
import net.minecraft.core.RegistryAccess
import net.minecraft.core.RegistryAccess.Frozen
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level

@SourceDebugExtension(["SMAP\nBountyTypeItemTag.kt\nKotlin\n*S Kotlin\n*F\n+ 1 BountyTypeItemTag.kt\nio/ejekta/bountiful/bounty/types/builtin/BountyTypeItemTag\n+ 2 _Maps.kt\nkotlin/collections/MapsKt___MapsKt\n*L\n1#1,87:1\n216#2,2:88\n*S KotlinDebug\n*F\n+ 1 BountyTypeItemTag.kt\nio/ejekta/bountiful/bounty/types/builtin/BountyTypeItemTag\n*L\n72#1:88,2\n*E\n"])
class BountyTypeItemTag : IBountyObjective {
   @JvmStatic
   public BountyTypeItemTag.Companion Companion = new BountyTypeItemTag.Companion(null);

   public open val id: ResourceLocation


   private fun entryAppliesToStack(entry: BountyDataEntry, stack: ItemStack): Boolean {
      return stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse(entry.getContent())));
   }

   public open fun isValid(entry: PoolEntry, server: MinecraftServer): Boolean {
      var var10000: Frozen = server.registries().compositeAccess();
      var var3: RegistryAccess = var10000 as RegistryAccess;
      var var10001: ResourceLocation = ResourceLocation.parse(entry.getContent());
      return !ExtMiscKt.getTagItems(var3, ExtMiscKt.getTagItemKey(var10001)).isEmpty();
   }

   private fun getCurrentStacks(entry: BountyDataEntry, player: Player): Map<ItemStack, Int>? {
      var var10000: NonNullList = player.getInventory().items;
      return ExtInventoryKt.collect(var10000 as java.util.List, entry.getAmount(), BountyTypeItemTag::getCurrentStacks$lambda$0);
   }

   public open fun textOnBounty(entry: BountyDataEntry, isObj: Boolean, player: Player, current: Int): List<MutableComponent> {
      var progress: Progress = this.getProgress(entry, player, current);
      var title: MutableComponent = if (entry.getName() != null) Component.literal(entry.getName()) else entry.getTranslation();
      var var10000: MutableComponent;
      if (isObj) {
         var10000 = title.copy().withStyle(progress.getColor()).append(this.colored(progress.getNeededText() as Component, ChatFormatting.WHITE) as Component);
      } else {
         if (isObj) {
            throw new NoWhenBranchMatchedException();
         }

         var10000 = progress.getGivingText();
         var10000 = var10000.append(this.colored(title as Component, entry.getRarity().getColor()) as Component);
      }

      return CollectionsKt.listOf(var10000);
   }

   public open fun textOnBoardSidebar(entry: BountyDataEntry, player: Player): List<Component> {
      return CollectionsKt.listOf(
         new MutableComponent[]{
            if (entry.getName() != null) Component.literal(entry.getName()) else entry.getTranslation(),
            Component.literal(entry.getContent()).withStyle(ChatFormatting.DARK_GRAY)
         }
      );
   }

   public open fun getProgress(entry: BountyDataEntry, player: Player, current: Int): Progress {
      var var5: Int;
      var var10000: Progress;
      label12: {
         var10000 = new Progress;
         var var10002: java.util.Map = this.getCurrentStacks(entry, player);
         if (var10002 != null) {
            var var4: java.util.Collection = var10002.values();
            if (var4 != null) {
               var5 = CollectionsKt.sumOfInt(var4);
               break label12;
            }
         }

         var5 = 0;
      }

      var10000./* $VF: Unable to resugar constructor */<init>(var5, entry.getAmount(), 0, 4, null);
      return var10000;
   }

   public open fun getNewCurrent(entry: BountyDataEntry, player: Player, current: Int): Int {
      var var10000: java.util.Map = this.getCurrentStacks(entry, player);
      if (var10000 != null) {
         var var4: java.util.Collection = var10000.values();
         if (var4 != null) {
            return CollectionsKt.sumOfInt(var4);
         }
      }

      return 0;
   }

   public open fun consumeObjectives(entry: BountyDataEntry, player: Player, current: Int): Boolean {
      var var10000: java.util.Map = this.getCurrentStacks(entry, player);
      var var14: Boolean;
      if (var10000 != null) {
         for (Entry element$iv : var10000.entrySet()) {
            (`element$iv`.getKey() as ItemStack).shrink((`element$iv`.getValue() as java.lang.Number).intValue());
         }

         var14 = true;
      } else {
         var14 = false;
      }

      return var14;
   }

   fun getDescription(entry: BountyDataEntry): MutableComponent {
      return DefaultImpls.getDescription(this, entry);
   }

   fun Pair<Integer, Integer>.isDone(): Boolean {
      return DefaultImpls.isDone(this, `$this$isDone`);
   }

   fun Pair<Integer, Integer>.getColor(): ChatFormatting {
      return DefaultImpls.getColor(this, `$this$color`);
   }

   fun Component.colored(progress: Pair<Integer, Integer>): MutableComponent {
      return DefaultImpls.colored(this, `$this$colored`, progress);
   }

   fun Component.colored(formatting: ChatFormatting): MutableComponent {
      return DefaultImpls.colored(this, `$this$colored`, formatting);
   }

   fun Pair<Integer, Integer>.getNeeded(): MutableComponent {
      return DefaultImpls.getNeeded(this, `$this$needed`);
   }

   fun Pair<Integer, Integer>.getGiving(): MutableComponent {
      return DefaultImpls.getGiving(this, `$this$giving`);
   }

   @JvmStatic
   fun `getCurrentStacks$lambda$0`(`this$0`: BountyTypeItemTag, `$entry`: BountyDataEntry, `$this$collect`: ItemStack): Boolean {
      return `this$0`.entryAppliesToStack(`$entry`, `$this$collect`);
   }

   companion object Companion private constructor() {
      private fun getTag(entry: BountyDataEntry): TagKey<Item> {
         return TagKey.create(Registries.ITEM, ResourceLocation.parse(entry.getContent()));
      }

      public fun getItems(world: Level, entry: BountyDataEntry): List<Item> {
         var var10000: RegistryAccess = world.registryAccess();
         var var10001: TagKey = this.getTag(entry);
         return ExtMiscKt.getTagItems(var10000, var10001);
      }
   }
}
