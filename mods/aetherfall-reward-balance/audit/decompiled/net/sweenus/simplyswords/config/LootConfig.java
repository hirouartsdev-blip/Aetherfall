package net.sweenus.simplyswords.config;

import com.google.common.collect.ImmutableMap;
import me.fzzyhmstrs.fzzy_config.annotations.Action;
import me.fzzyhmstrs.fzzy_config.annotations.RequiresAction;
import me.fzzyhmstrs.fzzy_config.annotations.Version;
import me.fzzyhmstrs.fzzy_config.api.ConfigApiJava;
import me.fzzyhmstrs.fzzy_config.validation.collection.ValidatedIdentifierMap;
import me.fzzyhmstrs.fzzy_config.validation.collection.ValidatedSet;
import me.fzzyhmstrs.fzzy_config.validation.collection.ValidatedIdentifierMap.Builder;
import me.fzzyhmstrs.fzzy_config.validation.minecraft.ValidatedIdentifier;
import me.fzzyhmstrs.fzzy_config.validation.minecraft.ValidatedRegistryType;
import me.fzzyhmstrs.fzzy_config.validation.misc.ValidatedBoolean;
import me.fzzyhmstrs.fzzy_config.validation.misc.ValidatedCondition;
import me.fzzyhmstrs.fzzy_config.validation.number.ValidatedFloat;
import me.fzzyhmstrs.fzzy_config.validation.number.ValidatedInt;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.sweenus.simplyswords.registry.ItemsRegistry;
import net.sweenus.simplyswords.registry.TagRegistry;

@RequiresAction(
   action = Action.RELOAD_DATA
)
@Version(
   version = 3
)
public class LootConfig extends ResettingConfig {
   public static final LootConfig INSTANCE = (LootConfig)ConfigApiJava.registerAndLoadConfig(LootConfig::new);
   public ValidatedBoolean enableLootDrops = new ValidatedBoolean(true);
   public ValidatedBoolean enableLootInVillages = new ValidatedBoolean(false);
   public ValidatedFloat standardLootTableWeight = new ValidatedFloat(0.1F, 100.0F, 0.0F);
   public ValidatedFloat rareLootTableWeight = new ValidatedFloat(0.4F, 100.0F, 0.0F);
   public ValidatedFloat runicLootTableWeight = new ValidatedFloat(0.7F, 100.0F, 0.0F);
   public ValidatedFloat uniqueLootTableWeight = new ValidatedFloat(0.05F, 100.0F, 0.0F);
   public ValidatedInt uniqueSoftPityStart = new ValidatedInt(25, 100000, 0);
   public ValidatedFloat uniqueSoftPityIncrement = new ValidatedFloat(0.2F, 100.0F, 0.0F);
   public ValidatedInt uniqueHardPity = new ValidatedInt(75, 100000, 1);
   public ValidatedInt tabletHardPity = new ValidatedInt(60, 100000, 1);
   public ValidatedCondition<Boolean> enableContainedRemnants = new ValidatedBoolean()
      .toCondition(
         () -> (Float)this.uniqueLootTableWeight.get() > 0.0F, Component.translatable("simplyswords.loot.enableContainedRemnants.condition"), () -> false
      )
      .withFailTitle(Component.translatable("simplyswords.loot.enableContainedRemnants.failTitle"));
   public ValidatedIdentifierMap<Float> uniqueLootTableOptions = new Builder()
      .keyHandler(
         ValidatedIdentifier.ofDynamicKey(
            BuiltInLootTables.END_CITY_TREASURE.location(),
            Registries.LOOT_TABLE,
            "simplyswords_no_blocks",
            (id, e) -> ((LootTable)e.value()).getParamSet() != LootContextParamSets.BLOCK
         )
      )
      .valueHandler(new ValidatedFloat(0.1F, 100.0F, 0.0F))
      .defaults(
         ImmutableMap.builder()
            .put(ResourceLocation.withDefaultNamespace("entities/ender_dragon"), 5.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/ruined_portal"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_armorer"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_butcher"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_cartographer"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_desert_house"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_fisher"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_fletcher"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_mason"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_plains_house"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_savanna_house"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_shepherd"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_snowy_house"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_taiga_house"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_tannery"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_temple"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_toolsmith"), 0.0F)
            .put(ResourceLocation.withDefaultNamespace("chests/village/village_weaponsmith"), 0.0F)
            .build()
      )
      .build();
   public ValidatedSet<Item> disabledUniqueWeaponLoot = ValidatedRegistryType.of(
         (Item)ItemsRegistry.ARCANETHYST.value(), BuiltInRegistries.ITEM, entry -> TagRegistry.isInTag(TagRegistry.lootableUniques, (Item)entry.value())
      )
      .toSet(new Item[0]);

   public static void init() {
   }

   public LootConfig() {
      super(ResourceLocation.fromNamespaceAndPath("simplyswords", "loot"));
   }
}
