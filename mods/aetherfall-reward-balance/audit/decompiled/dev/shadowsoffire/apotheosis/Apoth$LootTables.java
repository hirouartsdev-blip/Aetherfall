package dev.shadowsoffire.apotheosis;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootTable;

public final class Apoth$LootTables {
   public static final ResourceKey<LootTable> CHEST_VALUABLE = key("chests/chest_valuable");
   public static final ResourceKey<LootTable> SPAWNER_BRUTAL = key("chests/spawner_brutal");
   public static final ResourceKey<LootTable> SPAWNER_SWARM = key("chests/spawner_swarm");
   public static final ResourceKey<LootTable> TOME_TOWER = key("chests/tome_tower");
   public static final ResourceKey<LootTable> BONUS_BOSS_DROPS = key("entity/boss_drops");
   public static final ResourceKey<LootTable> BONUS_RARE_BOSS_DROPS = key("entity/rare_boss_drops");
   public static final ResourceKey<LootTable> TREASURE_GOBLIN = key("entity/treasure_goblin");

   private static ResourceKey<LootTable> key(String path) {
      return ResourceKey.create(Registries.LOOT_TABLE, Apotheosis.loc(path));
   }
}
