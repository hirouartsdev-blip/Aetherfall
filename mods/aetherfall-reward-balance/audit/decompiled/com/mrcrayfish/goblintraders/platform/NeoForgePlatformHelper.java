package com.mrcrayfish.goblintraders.platform;

import com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity;
import com.mrcrayfish.goblintraders.platform.services.IPlatformHelper;
import java.util.function.Supplier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.Item.Properties;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;

public class NeoForgePlatformHelper implements IPlatformHelper {
   @Override
   public SpawnEggItem createSpawnEgg(Supplier<EntityType<? extends AbstractGoblinEntity>> type, int primaryColour, int secondaryColour, Properties properties) {
      return new DeferredSpawnEggItem(type, primaryColour, secondaryColour, properties);
   }
}
