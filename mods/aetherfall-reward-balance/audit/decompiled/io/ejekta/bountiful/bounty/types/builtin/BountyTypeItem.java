package io.ejekta.bountiful.bounty.types.builtin

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.mojang.datafixers.util.Pair
import com.mojang.serialization.DynamicOps
import com.mojang.serialization.JsonOps
import io.ejekta.bountiful.Bountiful
import io.ejekta.bountiful.bounty.types.IBountyExchangeable
import io.ejekta.bountiful.bounty.types.Progress
import io.ejekta.bountiful.bounty.types.IBountyExchangeable.DefaultImpls
import io.ejekta.bountiful.components.BountyDataEntry
import io.ejekta.bountiful.data.PoolEntry
import io.ejekta.bountiful.util.ExtMiscKt
import io.ejekta.kambrik.bridge.KambridgeKt
import io.ejekta.kambrik.ext.ExtInventoryKt
import io.ejekta.kambrik.ext.ExtRegistryKt
import io.ejekta.kambrik.text.TextBuilderDSLKt
import java.util.ArrayList
import java.util.Optional
import java.util.Map.Entry
import kotlin.jvm.internal.SourceDebugExtension
import kotlin.jvm.internal.TypeIntrinsics
import kotlin.jvm.optionals.OptionalsKt
import net.minecraft.ChatFormatting
import net.minecraft.core.NonNullList
import net.minecraft.core.RegistryAccess
import net.minecraft.core.HolderLookup.Provider
import net.minecraft.core.RegistryAccess.Frozen
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.resources.RegistryOps
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.EnchantedBookItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.Item.TooltipContext
import net.minecraft.world.item.enchantment.ItemEnchantments
import net.minecraft.world.level.ItemLike
import net.minecraft.world.phys.Vec3

@SourceDebugExtension(["SMAP\nBountyTypeItem.kt\nKotlin\n*S Kotlin\n*F\n+ 1 BountyTypeItem.kt\nio/ejekta/bountiful/bounty/types/builtin/BountyTypeItem\n+ 2 _Collections.kt\nkotlin/collections/CollectionsKt___CollectionsKt\n+ 3 _Maps.kt\nkotlin/collections/MapsKt___MapsKt\n*L\n1#1,220:1\n1740#2,3:221\n1740#2,3:224\n1563#2:229\n1634#2,3:230\n216#3,2:227\n*S KotlinDebug\n*F\n+ 1 BountyTypeItem.kt\nio/ejekta/bountiful/bounty/types/builtin/BountyTypeItem\n*L\n64#1:221,3\n73#1:224,3\n137#1:229\n137#1:230,3\n127#1:227,2\n*E\n"])
class BountyTypeItem : IBountyExchangeable {
   @JvmStatic
   public BountyTypeItem.Companion Companion = new BountyTypeItem.Companion(null);

   public open val id: ResourceLocation


   public open fun isValid(entry: PoolEntry, server: MinecraftServer): Boolean {
      var var5: Boolean;
      if (StringsKt.startsWith$default(entry.getContent(), "#", false, 2, null)) {
         var var10000: Frozen = server.registryAccess();
         var var4: RegistryAccess = var10000 as RegistryAccess;
         var var10001: ResourceLocation = ResourceLocation.parse(StringsKt.substringAfter$default(entry.getContent(), "#", null, 2, null));
         var5 = !ExtMiscKt.getTagItems(var4, ExtMiscKt.getTagItemKey(var10001)).isEmpty();
      } else {
         var var6: BountyTypeItem.Companion = Companion;
         var var7: ResourceLocation = ResourceLocation.parse(entry.getContent());
         var5 = ExtRegistryKt.getId(var6.getItem(var7)) == ResourceLocation.parse(entry.getContent());
      }

      return var5;
   }

   private fun isSubset(sub: JsonElement?, sup: JsonElement?): Boolean {
      if (sub == null || sup == null) {
         return false;
      } else if (sub == sup) {
         return true;
      } else {
         var var10000: Boolean;
         if (sub.isJsonObject() && sup.isJsonObject()) {
            var var13: JsonObject = sub.getAsJsonObject();
            var var14: JsonObject = sup.getAsJsonObject();
            var var21: java.util.Set = var13.entrySet();
            var var15: java.lang.Iterable = var21;
            if (var21 !is java.util.Collection || !(var21 as java.util.Collection).isEmpty()) {
               var var17: java.util.Iterator = var15.iterator();

               while (true) {
                  if (!var17.hasNext()) {
                     var10000 = true;
                     break;
                  }

                  var i: Entry = var17.next() as Entry;
                  var key: java.lang.String = i.getKey() as java.lang.String;
                  if (!var14.has(key) || !this.isSubset(i.getValue() as JsonElement, var14.get(key))) {
                     var10000 = false;
                     break;
                  }
               }
            } else {
               var10000 = true;
            }
         } else if (sub.isJsonArray() && sup.isJsonArray()) {
            var subArr: JsonArray = sub.getAsJsonArray();
            var supArr: JsonArray = sup.getAsJsonArray();
            if (subArr.size() <= supArr.size()) {
               var `$this$all$iv`: java.lang.Iterable = RangesKt.until(0, subArr.size()) as java.lang.Iterable;
               if (`$this$all$iv` is java.util.Collection && (`$this$all$iv` as java.util.Collection).isEmpty()) {
                  var10000 = true;
               } else {
                  var var7: java.util.Iterator = `$this$all$iv`.iterator();

                  while (true) {
                     if (!var7.hasNext()) {
                        var10000 = true;
                        break;
                     }

                     var `element$iv`: Int = (var7 as IntIterator).nextInt();
                     if (!this.isSubset(subArr.get(`element$iv`), supArr.get(`element$iv`))) {
                        var10000 = false;
                        break;
                     }
                  }
               }

               if (var10000) {
                  return true;
               }
            }

            var10000 = false;
         } else {
            var10000 = sub == sup;
         }

         return var10000;
      }
   }

   private fun getCurrentStacks(entry: BountyDataEntry, player: Player): Map<ItemStack, Int> {
      var var10000: NonNullList = player.getInventory().items;
      return ExtInventoryKt.collect(var10000 as java.util.List, entry.getAmount(), BountyTypeItem::getCurrentStacks$lambda$2);
   }

   public open fun textOnBounty(entry: BountyDataEntry, isObj: Boolean, player: Player, current: Int): List<MutableComponent> {
      var progress: Progress = this.getProgress(entry, player, current);
      var var10000: BountyTypeItem.Companion = Companion;
      var var10002: RegistryAccess = player.level().registryAccess();
      var itemName: java.util.List = var10000.getItemName(entry, var10002);
      var itemLine: MutableComponent = (itemName.get(0) as MutableComponent).copy();
      var var10: MutableComponent;
      if (isObj) {
         var10 = itemLine.withStyle(progress.getColor()).append(this.colored(progress.getNeededText() as Component, ChatFormatting.WHITE) as Component);
      } else {
         if (isObj) {
            throw new NoWhenBranchMatchedException();
         }

         var var11: MutableComponent = progress.getGivingText();
         var10 = var11.append(this.colored(itemLine as Component, entry.getRarity().getColor()) as Component);
      }

      return CollectionsKt.plus(CollectionsKt.listOf(var10), CollectionsKt.drop(itemName, 1));
   }

   public open fun textOnBoardSidebar(entry: BountyDataEntry, player: Player): List<Component> {
      var var10000: BountyTypeItem.Companion = Companion;
      var var10002: RegistryAccess = player.level().registryAccess();
      var var3: java.util.List = var10000.getItemStack(entry, var10002).getTooltipLines(TooltipContext.EMPTY, player, TooltipFlag.NORMAL as TooltipFlag);
      return var3;
   }

   public open fun getProgress(entry: BountyDataEntry, player: Player, current: Int): Progress {
      return new Progress(CollectionsKt.sumOfInt(this.getCurrentStacks(entry, player).values()), entry.getAmount(), 0, 4, null);
   }

   public open fun getNewCurrent(entry: BountyDataEntry, player: Player, current: Int): Int {
      return CollectionsKt.sumOfInt(this.getCurrentStacks(entry, player).values());
   }

   public open fun consumeObjectives(entry: BountyDataEntry, player: Player, current: Int): Boolean {
      var currStacks: java.util.Map = this.getCurrentStacks(entry, player);
      if (CollectionsKt.sumOfInt(currStacks.values()) < entry.getAmount()) {
         return false;
      } else {
         for (Entry element$iv : currStacks.entrySet()) {
            (`element$iv`.getKey() as ItemStack).shrink((`element$iv`.getValue() as java.lang.Number).intValue());
         }

         return true;
      }
   }

   public open fun giveReward(entry: BountyDataEntry, player: Player) {
      var item: Item = Companion.getItem(entry);
      var `$this$map$iv`: java.lang.Iterable = CollectionsKt.chunked(RangesKt.until(0, entry.getAmount()) as java.lang.Iterable, item.getDefaultMaxStackSize());
      var pos: java.util.Collection = new ArrayList(CollectionsKt.collectionSizeOrDefault(`$this$map$iv`, 10));

      for (Object item$iv$iv : $this$map$iv) {
         pos.add((`$this$giveReward_u24lambda_u246` as java.util.List).size());
      }

      var var15: java.util.Iterator = (pos as java.util.List).iterator();

      while (var15.hasNext()) {
         var var16: Int = (var15.next() as java.lang.Number).intValue();
         var var17: JsonObject = entry.getData();
         var var10000: ItemStack;
         if (var17 == null) {
            var10000 = new ItemStack(item as ItemLike, var16);
         } else {
            var var20: JsonObject = new JsonObject();
            var20.addProperty("id", java.lang.String.valueOf(ExtRegistryKt.getId(item)));
            var20.addProperty("count", var16);
            var20.add("components", var17 as JsonElement);
            var var27: Optional = ItemStack.CODEC
               .decode(RegistryOps.create(JsonOps.INSTANCE as DynamicOps, player.registryAccess() as Provider) as DynamicOps, var20)
               .result();
            var var25: Pair = OptionalsKt.getOrNull(var27) as Pair;
            if (var25 == null) {
               Bountiful.Companion.getLOGGER().warn("Decoding item to give resulted in null");
               continue;
            }

            var10000 = var25.getFirst() as ItemStack;
         }

         if (!player.addItem(var10000)) {
            var var18: Vec3 = player.position();
            var var22: ItemEntity = new ItemEntity(player.level(), var18.x, var18.y, var18.z, var10000);
            var22.setPickUpDelay(0);
            player.level().addFreshEntity(var22 as Entity);
         }
      }
   }

   fun getDescription(entry: BountyDataEntry): MutableComponent {
      return DefaultImpls.getDescription(this, entry);
   }

   fun kotlinPair<Integer, Integer>.isDone(): Boolean {
      return DefaultImpls.isDone(this, `$this$isDone`);
   }

   fun kotlinPair<Integer, Integer>.getColor(): ChatFormatting {
      return DefaultImpls.getColor(this, `$this$color`);
   }

   fun Component.colored(progress: kotlinPair<Integer, Integer>): MutableComponent {
      return DefaultImpls.colored(this, `$this$colored`, progress);
   }

   fun Component.colored(formatting: ChatFormatting): MutableComponent {
      return DefaultImpls.colored(this, `$this$colored`, formatting);
   }

   fun kotlinPair<Integer, Integer>.getNeeded(): MutableComponent {
      return DefaultImpls.getNeeded(this, `$this$needed`);
   }

   fun kotlinPair<Integer, Integer>.getGiving(): MutableComponent {
      return DefaultImpls.getGiving(this, `$this$giving`);
   }

   @JvmStatic
   fun `getCurrentStacks$lambda$2`(`$entry`: BountyDataEntry, `$player`: Player, `this$0`: BountyTypeItem, `$this$collect`: ItemStack): Boolean {
      var sameId: Boolean = java.lang.String.valueOf(ExtRegistryKt.getId(`$this$collect`)) == `$entry`.getContent();
      if (`$entry`.getData() == null) {
         return sameId;
      } else if (!sameId) {
         return false;
      } else {
         var var10001: RegistryAccess = `$player`.registryAccess();
         var itemJson: JsonObject = ExtMiscKt.asComponentJson(`$this$collect`, var10001 as Provider);
         var var10000: JsonObject = `$entry`.getData();
         if (var10000 != null) {
            var var7: java.util.Set = var10000.keySet();
            if (var7 != null) {
               return var7.isEmpty() || `this$0`.isSubset(var10000 as JsonElement, itemJson as JsonElement);
            }
         }

         return false || `this$0`.isSubset(var10000 as JsonElement, itemJson as JsonElement);
      }
   }

   @SourceDebugExtension(["SMAP\nBountyTypeItem.kt\nKotlin\n*S Kotlin\n*F\n+ 1 BountyTypeItem.kt\nio/ejekta/bountiful/bounty/types/builtin/BountyTypeItem$Companion\n+ 2 fake.kt\nkotlin/jvm/internal/FakeKt\n*L\n1#1,220:1\n1#2:221\n*E\n"])
   companion object Companion private constructor() {
      public fun getItem(entry: BountyDataEntry): Item {
         var var10001: ResourceLocation = ResourceLocation.parse(entry.getContent());
         return this.getItem(var10001);
      }

      public fun getItem(id: ResourceLocation): Item {
         var var10000: Any = BuiltInRegistries.ITEM.get(id);
         return var10000 as Item;
      }

      public fun getItemStack(entry: BountyDataEntry, access: RegistryAccess): ItemStack {
         var item: Item = this.getItem(entry);
         var regOps: RegistryOps = RegistryOps.create(JsonOps.INSTANCE as DynamicOps, access as Provider);
         var itemDone: JsonObject = new JsonObject();
         itemDone.addProperty("id", java.lang.String.valueOf(ExtRegistryKt.getId(item)));
         itemDone.addProperty("count", entry.getAmount());
         itemDone.add("components", entry.getData() as JsonElement);
         var var9: Optional = ItemStack.CODEC.decode(regOps as DynamicOps, itemDone).result();
         var var10000: Pair = OptionalsKt.getOrNull(var9) as Pair;
         if (var10000 != null) {
            var var10: ItemStack = var10000.getFirst() as ItemStack;
            if (var10 != null) {
               return var10;
            }
         }

         return new ItemStack(Items.STICK as ItemLike);
      }

      public fun getItemName(entry: BountyDataEntry, access: RegistryAccess): List<MutableComponent> {
         var itemStack: ItemStack = this.getItemStack(entry, access);
         var var12: java.util.List = CollectionsKt.mutableListOf(new MutableComponent[]{itemStack.getHoverName().copy()});
         if (itemStack.getItem() is EnchantedBookItem || itemStack.getItem().isEnchantable(itemStack) && KambridgeKt.getKambridge().isOnClient()) {
            var var14: java.util.List = new ArrayList();
            var ec: Any = itemStack.get(DataComponents.ENCHANTMENTS);
            var var10000: ItemEnchantments = (if (ec as ItemEnchantments == null || !(ec as ItemEnchantments).isEmpty()) ec else null) as ItemEnchantments;
            if (var10000 == null) {
               var10000 = itemStack.get(DataComponents.STORED_ENCHANTMENTS) as ItemEnchantments;
            }

            if (var10000 != null) {
               var var16: java.util.List = TypeIntrinsics.asMutableList(var14);
               var10000.addToTooltip(
                  TooltipContext.of(access as Provider), p0 -> `$this$getItemName_u24lambda_u242_u24add`.add(p0), TooltipFlag.NORMAL as TooltipFlag
               );

               for (MutableComponent extraTip : var14) {
                  var var10001: MutableComponent = TextBuilderDSLKt.textLiteral$default("* ", null, 2, null).append(extraTip as Component);
                  var12.add(var10001);
               }
            }
         }

         return var12;
      }
   }
}
