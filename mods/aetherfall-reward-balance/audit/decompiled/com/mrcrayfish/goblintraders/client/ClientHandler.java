package com.mrcrayfish.goblintraders.client;

import com.mrcrayfish.goblintraders.client.renderer.entity.GoblinModelLayers;
import com.mrcrayfish.goblintraders.client.renderer.entity.GoblinTraderRenderer;
import com.mrcrayfish.goblintraders.client.renderer.entity.model.GoblinTraderModel;
import com.mrcrayfish.goblintraders.core.ModEntities;
import com.mrcrayfish.goblintraders.core.ModItems;
import com.mrcrayfish.goblintraders.core.ModMenuTypes;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.ItemLike;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.EventBusSubscriber.Bus;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

@EventBusSubscriber(
   modid = "goblintraders",
   value = {Dist.CLIENT},
   bus = Bus.MOD
)
public class ClientHandler {
   @SubscribeEvent
   private static void registerEntityRenderers(RegisterRenderers event) {
      event.registerEntityRenderer((EntityType)ModEntities.GOBLIN_TRADER.get(), GoblinTraderRenderer::new);
      event.registerEntityRenderer((EntityType)ModEntities.VEIN_GOBLIN_TRADER.get(), GoblinTraderRenderer::new);
   }

   @SubscribeEvent
   private static void registerEntityRenderers(RegisterLayerDefinitions event) {
      event.registerLayerDefinition(GoblinModelLayers.GOBLIN_TRADER, GoblinTraderModel::createBodyLayer);
      event.registerLayerDefinition(GoblinModelLayers.VEIN_GOBLIN_TRADER, GoblinTraderModel::createBodyLayer);
   }

   @SubscribeEvent
   private static void onRegisterCreativeTab(BuildCreativeModeTabContentsEvent event) {
      if (event.getTabKey().equals(CreativeModeTabs.SPAWN_EGGS)) {
         event.accept((ItemLike)ModItems.GOBLIN_TRADER_SPAWN_EGG.get());
         event.accept((ItemLike)ModItems.VEIN_GOBLIN_TRADER_SPAWN_EGG.get());
      }
   }

   @SubscribeEvent
   private static void registerMenuScreens(RegisterMenuScreensEvent event) {
      event.register((MenuType)ModMenuTypes.GOBLIN_MERCHANT.get(), MerchantScreen::new);
   }
}
