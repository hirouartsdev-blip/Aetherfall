package com.mrcrayfish.goblintraders.core;

import com.mrcrayfish.framework.api.registry.RegistryContainer;
import com.mrcrayfish.framework.api.registry.RegistryEntry;
import com.mrcrayfish.goblintraders.platform.Services;
import com.mrcrayfish.goblintraders.util.Utils;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.Item.Properties;

@RegistryContainer
public class ModItems {
   public static final RegistryEntry<SpawnEggItem> GOBLIN_TRADER_SPAWN_EGG = RegistryEntry.item(
      Utils.resource("goblin_trader_spawn_egg"), () -> Services.PLATFORM.createSpawnEgg(ModEntities.GOBLIN_TRADER::get, 5089092, 3239773, new Properties())
   );
   public static final RegistryEntry<SpawnEggItem> VEIN_GOBLIN_TRADER_SPAWN_EGG = RegistryEntry.item(
      Utils.resource("vein_goblin_trader_spawn_egg"),
      () -> Services.PLATFORM.createSpawnEgg(ModEntities.VEIN_GOBLIN_TRADER::get, 15964206, 16014111, new Properties())
   );
}
