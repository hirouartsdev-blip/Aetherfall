package com.lootintegrations;

import com.cupboard.config.CupboardConfig;
import com.lootintegrations.config.CommonConfiguration;
import com.lootintegrations.event.EventHandler;
import java.util.Random;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod("lootintegrations")
public class LootintegrationsMod {
   public static final String MODID = "lootintegrations";
   public static final Logger LOGGER = LogManager.getLogger();
   public static CupboardConfig<CommonConfiguration> config = new CupboardConfig("lootintegrations", new CommonConfiguration());
   public static Random rand = new Random();

   public LootintegrationsMod(IEventBus modEventBus, ModContainer modContainer) {
      NeoForge.EVENT_BUS.register(EventHandler.class);
      modEventBus.addListener(this::setup);
   }

   private void setup(FMLCommonSetupEvent event) {
      LOGGER.info("lootintegrations mod initialized");
   }

   public static ResourceLocation getLootTableId(LootTable table, MinecraftServer server) {
      return ((Registry)server.reloadableRegistries().get().registry(Registries.LOOT_TABLE).get()).getKey(table);
   }

   public static ResourceLocation resFor(String path) {
      return ResourceLocation.fromNamespaceAndPath("lootintegrations", path);
   }
}
