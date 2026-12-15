package com.lootintegrations.event;

import com.lootintegrations.LootintegrationsMod;
import com.lootintegrations.config.CommonConfiguration;
import com.lootintegrations.loot.LootModifierManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.ClickEvent.Action;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

public class EventHandler {
   @SubscribeEvent
   public static void onAddReloadListenerEvent(AddReloadListenerEvent event) {
      event.addListener(new LootModifierManager());
   }

   @SubscribeEvent
   public static void playerClickBlockEvent(RightClickBlock event) {
      if (((CommonConfiguration)LootintegrationsMod.config.getCommonConfig()).showcontainerloottable && !event.getLevel().isClientSide()) {
         BlockEntity te = event.getEntity().level().getBlockEntity(event.getPos());
         if (te instanceof RandomizableContainerBlockEntity && ((RandomizableContainerBlockEntity)te).getLootTable() != null) {
            event.getEntity()
               .sendSystemMessage(
                  Component.literal("[Loottable: " + ((RandomizableContainerBlockEntity)te).getLootTable().location() + "]")
                     .setStyle(
                        Style.EMPTY
                           .withColor(ChatFormatting.GOLD)
                           .withClickEvent(
                              new ClickEvent(Action.COPY_TO_CLIPBOARD, ((RandomizableContainerBlockEntity)te).getLootTable().location().toString())
                           )
                     )
               );
         }
      }
   }
}
