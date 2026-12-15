package com.mrcrayfish.goblintraders.platform.services;

import com.mrcrayfish.goblintraders.entity.AbstractGoblinEntity;
import java.util.function.Supplier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.Item.Properties;

public interface IPlatformHelper {
   SpawnEggItem createSpawnEgg(Supplier<EntityType<? extends AbstractGoblinEntity>> var1, int var2, int var3, Properties var4);
}
