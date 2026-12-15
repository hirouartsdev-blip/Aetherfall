package io.ejekta.bountiful.components

import io.ejekta.bountiful.Bountiful
import io.ejekta.bountiful.bounty.types.IBountyObjective
import io.ejekta.bountiful.bounty.types.IBountyReward
import io.ejekta.bountiful.bounty.types.IBountyType
import io.ejekta.bountiful.bounty.types.Progress
import io.ejekta.bountiful.content.BountifulContent
import io.ejekta.bountiful.messages.OnBountyComplete
import io.ejekta.kambrik.text.KambrikTextBuilder
import io.ejekta.kambrik.text.TextBuilderDSLKt
import java.util.ArrayList
import java.util.Arrays
import java.util.LinkedHashMap
import java.util.Map.Entry
import kotlin.jvm.internal.SourceDebugExtension
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponentType
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level

@SourceDebugExtension(["SMAP\nBountyStack.kt\nKotlin\n*S Kotlin\n*F\n+ 1 BountyStack.kt\nio/ejekta/bountiful/components/BountyStack\n+ 2 _Collections.kt\nkotlin/collections/CollectionsKt___CollectionsKt\n+ 3 Maps.kt\nkotlin/collections/MapsKt__MapsKt\n+ 4 fake.kt\nkotlin/jvm/internal/FakeKt\n*L\n1#1,209:1\n1285#2,2:210\n1299#2,4:212\n1252#2,4:218\n1740#2,3:223\n1740#2,3:226\n1740#2,3:229\n1563#2:232\n1634#2,3:233\n1563#2:236\n1634#2,3:237\n480#3:216\n426#3:217\n1#4:222\n*S KotlinDebug\n*F\n+ 1 BountyStack.kt\nio/ejekta/bountiful/components/BountyStack\n*L\n27#1:210,2\n27#1:212,4\n29#1:218,4\n69#1:223,3\n75#1:226,3\n81#1:229,3\n142#1:232\n142#1:233,3\n146#1:236\n146#1:237,3\n29#1:216\n29#1:217\n*E\n"])
class BountyStack(stack: ItemStack) {
   public final val stack: ItemStack
   public final var completion: Map<BountyDataEntry, Int>
      public final get() {
         var var14: java.util.Map;
         label23: {
            var var10000: BountyCompletion = this.stack.get(BountifulContent.INSTANCE.getBOUNTY_COMPLETION()) as BountyCompletion;
            if (var10000 != null) {
               var14 = var10000.amounts();
               if (var14 != null) {
                  break label23;
               }
            }

            var14 = MapsKt.emptyMap();
         }

         var completionMap: java.util.Map = var14;
         var `$this$associateWith$iv`: java.lang.Iterable = this.getObjs();
         var `result$iv`: LinkedHashMap = new LinkedHashMap(
            RangesKt.coerceAtLeast(MapsKt.mapCapacity(CollectionsKt.collectionSizeOrDefault(`$this$associateWith$iv`, 10)), 16)
         );

         for (Object element$iv$iv : $this$associateWith$iv) {
            var14 = `result$iv`;
            var var16: Int = completionMap.get((`element$iv$iv` as BountyDataEntry).getId()) as Integer;
            var14.put(`element$iv$iv`, Integer.valueOf((int)(var16 ?: 0)));
         }

         return `result$iv`;
      }

      public final set(value) {
         var var10000: ItemStack = this.stack;
         var var18: DataComponentType = BountifulContent.INSTANCE.getBOUNTY_COMPLETION();
         var `destination$iv$iv`: java.util.Map = new LinkedHashMap(MapsKt.mapCapacity(value.size()));

         var `$this$associateByTo$iv$iv$iv`: java.lang.Iterable;
         for (Object element$iv$iv$iv : $this$associateByTo$iv$iv$iv) {
            `destination$iv$iv`.put(((`element$iv$iv$iv` as Entry).getKey() as BountyDataEntry).getId(), (`element$iv$iv$iv` as Entry).getValue());
         }

         var10000.set(var18, new BountyCompletion(`destination$iv$iv`));
      }

   public final var info: BountyInfo
      public final get() {
         var var10000: BountyInfo = this.stack.get(BountifulContent.INSTANCE.getBOUNTY_INFO()) as BountyInfo;
         if (var10000 == null) {
            var10000 = BountyInfo.Companion.getEMPTY();
         }

         return var10000;
      }

      public final set(value) {
         this.stack.set(BountifulContent.INSTANCE.getBOUNTY_INFO(), value);
      }

   public final var objs: List<BountyDataEntry>
      public final get() {
         var var10000: java.util.List = this.stack.get(BountifulContent.INSTANCE.getBOUNTY_OBJS()) as java.util.List;
         if (var10000 == null) {
            var10000 = CollectionsKt.emptyList();
         }

         return var10000;
      }

      public final set(value) {
         this.stack.set(BountifulContent.INSTANCE.getBOUNTY_OBJS(), value);
      }

   public final var rews: List<BountyDataEntry>
      public final get() {
         var var10000: java.util.List = this.stack.get(BountifulContent.INSTANCE.getBOUNTY_REWS()) as java.util.List;
         if (var10000 == null) {
            var10000 = CollectionsKt.emptyList();
         }

         return var10000;
      }

      public final set(value) {
         this.stack.set(BountifulContent.INSTANCE.getBOUNTY_REWS(), value);
      }

   public final var ping: Boolean
      public final get() {
         return this.stack.get(BountifulContent.INSTANCE.getBOUNTY_PING()) == true;
      }

      public final set(value) {
         this.stack.set(BountifulContent.INSTANCE.getBOUNTY_PING(), value);
      }


   init {
      this.stack = stack;
   }

   public fun progressOf(entry: BountyDataEntry): Int {
      var var10000: Int = this.getCompletion().get(entry);
      return var10000 ?: 0;
   }

   public fun advance(entry: BountyDataEntry) {
      var var2: java.util.Map = MapsKt.toMutableMap(this.getCompletion());
      var var10000: Int = var2.get(entry) as Integer;
      var2.put(entry, (var10000 ?: 0) + 1);
      this.setCompletion(var2);
   }

   public fun advance(objId: String) {
      var var4: java.util.Iterator = this.getCompletion().keySet().iterator();

      var var10000: Any;
      while (true) {
         if (var4.hasNext()) {
            var var5: Any = var4.next();
            if (!((var5 as BountyDataEntry).getId() == objId)) {
               continue;
            }

            var10000 = var5;
            break;
         }

         var10000 = null;
         break;
      }

      var compKey: BountyDataEntry = var10000 as BountyDataEntry;
      if (var10000 as BountyDataEntry != null) {
         this.advance(compKey);
      }
   }

   public fun setPickedUp(time: Long) {
      this.setInfo(BountyInfo.copy$default(this.getInfo(), null, 0L, 0L, time, null, null, null, 119, null));
   }

   private fun hasFinishedObjectives(player: Player): Boolean {
      var `$this$all$iv`: java.lang.Iterable = this.getObjs();
      var var8: Boolean;
      if (`$this$all$iv` is java.util.Collection && (`$this$all$iv` as java.util.Collection).isEmpty()) {
         var8 = true;
      } else {
         var var4: java.util.Iterator = `$this$all$iv`.iterator();

         while (true) {
            if (!var4.hasNext()) {
               var8 = true;
               break;
            }

            var it: BountyDataEntry = var4.next() as BountyDataEntry;
            var var10000: IBountyType = it.getLogic();
            if (!(var10000 as IBountyObjective).getProgress(it, player, this.progressOf(it)).isComplete()) {
               var8 = false;
               break;
            }
         }
      }

      return var8;
   }

   private fun consumeObjectives(player: Player): Boolean {
      var `$this$all$iv`: java.lang.Iterable = this.getObjs();
      var var10000: Boolean;
      if (`$this$all$iv` is java.util.Collection && (`$this$all$iv` as java.util.Collection).isEmpty()) {
         var10000 = true;
      } else {
         for (Object element$iv : $this$all$iv) {
            var it: BountyDataEntry = `element$iv` as BountyDataEntry;
            var var8: IBountyType = (`element$iv` as BountyDataEntry).getLogic();
            if ((var8 as? IBountyObjective) == null || !(var8 as? IBountyObjective).consumeObjectives(it, player, this.progressOf(it))) {
               return false;
            }
         }

         var10000 = true;
      }

      return var10000;
   }

   private fun isDone(player: Player): Boolean {
      var `$this$all$iv`: java.lang.Iterable = this.getObjs();
      var var11: Boolean;
      if (`$this$all$iv` is java.util.Collection && (`$this$all$iv` as java.util.Collection).isEmpty()) {
         var11 = true;
      } else {
         label56: {
            for (Object element$iv : $this$all$iv) {
               label41: {
                  var it: BountyDataEntry = `element$iv` as BountyDataEntry;
                  var var8: IBountyType = (`element$iv` as BountyDataEntry).getLogic();
                  var var10000: IBountyObjective = var8 as? IBountyObjective;
                  if ((var8 as? IBountyObjective) != null) {
                     var var9: Progress = var10000.getProgress(it, player, this.progressOf(it));
                     if (var9 != null) {
                        var11 = var9.isComplete();
                        break label41;
                     }
                  }

                  var11 = false;
               }

               if (!var11) {
                  var11 = false;
                  break label56;
               }
            }

            var11 = true;
         }
      }

      if (var11) {
         var var12: BountyInfo = this.getInfo();
         var var10001: Level = player.level();
         if (var12.timeLeftTicks(var10001) > 0L) {
            return true;
         }
      }

      return false;
   }

   private fun rewardPlayer(player: Player) {
      player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F, 1.0F);
      var var2: java.lang.Iterable = this.getRews();
      var reward: Int = 0;

      for (Object var5 : var2) {
         reward += (var5 as BountyDataEntry).getRarity().ordinal() * 2 + 1;
      }

      player.giveExperiencePoints(reward);

      for (BountyDataEntry rewardx : this.getRews()) {
         var var10000: IBountyType = rewardx.getLogic();
         (var10000 as IBountyReward).giveReward(rewardx, player);
      }
   }

   public fun tryCashIn(player: Player): Boolean {
      var var10000: BountyInfo = this.getInfo();
      var var10001: Level = player.level();
      if (var10000.timeLeftTicks(var10001) <= 0L) {
         player.displayClientMessage(Component.translatable("bountiful.bounty.expired") as Component, false);
         return false;
      } else {
         var var2: Boolean;
         if (this.hasFinishedObjectives(player)) {
            this.consumeObjectives(player);
            this.rewardPlayer(player);
            var2 = true;
         } else {
            player.displayClientMessage(Component.translatable("bountiful.tooltip.requirements") as Component, false);
            var2 = false;
         }

         return var2;
      }
   }

   public fun checkForCompletionAndAlert(player: Player) {
      if (this.isDone(player)) {
         if (!this.getPing()) {
            this.setPing(true);
            var playAction: OnBountyComplete = new OnBountyComplete(1.0F, 1.0F);
            if (player is ServerPlayer) {
               playAction.sendToClient(player as ServerPlayer);
            } else {
               playAction.runLocally(player);
            }
         }
      } else {
         this.setPing(false);
      }
   }

   public fun genTooltip(isServer: Boolean, flag: TooltipFlag): List<MutableComponent> {
      if (isServer) {
         return CollectionsKt.emptyList();
      } else {
         var var10000: LocalPlayer = Minecraft.getInstance().player;
         if (var10000 == null) {
            return CollectionsKt.emptyList();
         } else {
            var player: LocalPlayer = var10000;
            var var4: java.util.List = CollectionsKt.createListBuilder();
            var var10001: MutableComponent = Component.translatable("bountiful.tooltip.required").withStyle(ChatFormatting.GOLD).append(":");
            var4.add(var10001);
            var objW: java.lang.Iterable = this.getObjs();
            var `destination$iv$iv`: java.util.Collection = new ArrayList(CollectionsKt.collectionSizeOrDefault(objW, 10));

            for (Object item$iv$iv : objW) {
               `destination$iv$iv`.add((var14 as BountyDataEntry).textOnBounty(player as Player, true, this.progressOf(var14 as BountyDataEntry)));
            }

            var4.addAll(CollectionsKt.flatten(`destination$iv$iv` as java.util.List));
            var10001 = Component.translatable("bountiful.tooltip.rewards").withStyle(ChatFormatting.GOLD).append(":");
            var4.add(var10001);
            objW = this.getRews();
            `destination$iv$iv` = new ArrayList(CollectionsKt.collectionSizeOrDefault(objW, 10));

            for (Object item$iv$iv : objW) {
               `destination$iv$iv`.add((var27 as BountyDataEntry).textOnBounty(player as Player, false, this.progressOf(var27 as BountyDataEntry)));
            }

            var4.addAll(CollectionsKt.flatten(`destination$iv$iv` as java.util.List));
            if (flag == TooltipFlag.ADVANCED && Bountiful.Companion.getPackMode()) {
               var10001 = Component.literal("Bountiful Debug Info:").withStyle(ChatFormatting.GOLD);
               var4.add(var10001);
               var4.add(TextBuilderDSLKt.textLiteral("Time (Took:Left): ", BountyStack::genTooltip$lambda$27$lambda$13));
               if (this.getInfo().targetRatio() != null) {
                  var var21: java.util.List = this.getInfo().objWorths();
                  var var23: java.util.List = this.getInfo().rewWorths();
                  var worthRatio: Double = (double)(if (var21 != null) CollectionsKt.sumOfInt(var21) else 0)
                     / (if (var23 != null) (double)CollectionsKt.sumOfInt(var23) else java.lang.Double.MAX_VALUE);
                  if (var21 != null) {
                     var4.add(TextBuilderDSLKt.textLiteral("Obj Worths: ", BountyStack::genTooltip$lambda$27$lambda$17$lambda$16));
                  }

                  if (var23 != null) {
                     var4.add(TextBuilderDSLKt.textLiteral("Rew Worths: ", BountyStack::genTooltip$lambda$27$lambda$21$lambda$20));
                  }

                  var4.add(TextBuilderDSLKt.textLiteral("Worth Ratio (Expt:Actl): ", BountyStack::genTooltip$lambda$27$lambda$24));
                  var4.add(TextBuilderDSLKt.textLiteral("Flags: ", BountyStack::genTooltip$lambda$27$lambda$26));
               }
            }

            return CollectionsKt.build(var4);
         }
      }
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$13$lambda$11`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$13$lambda$12`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun `genTooltip$lambda$27$lambda$13`(`this$0`: BountyStack, `$player`: LocalPlayer, `$this$textLiteral`: KambrikTextBuilder): Unit {
      `$this$textLiteral`.format(new ChatFormatting[]{ChatFormatting.DARK_GRAY});
      var var10001: BountyInfo = `this$0`.getInfo();
      var var10002: Level = `$player`.level();
      `$this$textLiteral`.addLiteral(java.lang.String.valueOf(var10001.timeTakenSecs(var10002)), BountyStack::genTooltip$lambda$27$lambda$13$lambda$11);
      KambrikTextBuilder.addLiteral$default(`$this$textLiteral`, ":", null, 2, null);
      var10001 = `this$0`.getInfo();
      var10002 = `$player`.level();
      `$this$textLiteral`.addLiteral(java.lang.String.valueOf(var10001.timeLeftSecs(var10002)), BountyStack::genTooltip$lambda$27$lambda$13$lambda$12);
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$17$lambda$16$lambda$14`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$17$lambda$16$lambda$15`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun `genTooltip$lambda$27$lambda$17$lambda$16`(`$it`: java.util.List, `$this$textLiteral`: KambrikTextBuilder): Unit {
      `$this$textLiteral`.format(new ChatFormatting[]{ChatFormatting.DARK_GRAY});
      `$this$textLiteral`.addLiteral(`$it`.toString(), BountyStack::genTooltip$lambda$27$lambda$17$lambda$16$lambda$14);
      KambrikTextBuilder.addLiteral$default(`$this$textLiteral`, ", Sum: ", null, 2, null);
      `$this$textLiteral`.addLiteral(java.lang.String.valueOf(CollectionsKt.sumOfInt(`$it`)), BountyStack::genTooltip$lambda$27$lambda$17$lambda$16$lambda$15);
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$21$lambda$20$lambda$18`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$21$lambda$20$lambda$19`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun `genTooltip$lambda$27$lambda$21$lambda$20`(`$it`: java.util.List, `$this$textLiteral`: KambrikTextBuilder): Unit {
      `$this$textLiteral`.format(new ChatFormatting[]{ChatFormatting.DARK_GRAY});
      `$this$textLiteral`.addLiteral(`$it`.toString(), BountyStack::genTooltip$lambda$27$lambda$21$lambda$20$lambda$18);
      KambrikTextBuilder.addLiteral$default(`$this$textLiteral`, ", Sum: ", null, 2, null);
      `$this$textLiteral`.addLiteral(java.lang.String.valueOf(CollectionsKt.sumOfInt(`$it`)), BountyStack::genTooltip$lambda$27$lambda$21$lambda$20$lambda$19);
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$24$lambda$22`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$24$lambda$23`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun `genTooltip$lambda$27$lambda$24`(`this$0`: BountyStack, `$worthRatio`: Double, `$this$textLiteral`: KambrikTextBuilder): Unit {
      `$this$textLiteral`.format(new ChatFormatting[]{ChatFormatting.DARK_GRAY});
      var var5: Array<Any> = new Object[]{`this$0`.getInfo().targetRatio()};
      var var10001: java.lang.String = java.lang.String.format("%.2f", Arrays.copyOf(var5, var5.length));
      `$this$textLiteral`.addLiteral(var10001, BountyStack::genTooltip$lambda$27$lambda$24$lambda$22);
      KambrikTextBuilder.addLiteral$default(`$this$textLiteral`, ":", null, 2, null);
      var5 = new Object[]{`$worthRatio`};
      var10001 = java.lang.String.format("%.2f", Arrays.copyOf(var5, var5.length));
      `$this$textLiteral`.addLiteral(var10001, BountyStack::genTooltip$lambda$27$lambda$24$lambda$23);
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$26$lambda$25`(): Unit {
      `$this$addLiteral`.format(new ChatFormatting[]{ChatFormatting.GRAY});
      return Unit.INSTANCE;
   }

   @JvmStatic
   fun KambrikTextBuilder.`genTooltip$lambda$27$lambda$26`(): Unit {
      `$this$textLiteral`.format(new ChatFormatting[]{ChatFormatting.DARK_GRAY});
      `$this$textLiteral`.addLiteral("TODO", BountyStack::genTooltip$lambda$27$lambda$26$lambda$25);
      return Unit.INSTANCE;
   }
}
