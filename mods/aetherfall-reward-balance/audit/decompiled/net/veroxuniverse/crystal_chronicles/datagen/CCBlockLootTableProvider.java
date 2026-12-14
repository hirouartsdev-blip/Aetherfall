package net.veroxuniverse.crystal_chronicles.datagen;

import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.HolderLookup.RegistryLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootTable.Builder;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.MatchTool;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;
import net.veroxuniverse.crystal_chronicles.registry.CCBlocks;

public class CCBlockLootTableProvider extends BlockLootSubProvider {
   private static final Set<Block> EXCLUDED_LOOT_BLOCKS = Set.of(
      (Block)CCBlocks.ALVEOLUS_BLOCK.get(),
      (Block)CCBlocks.FAT_TISSUE_BLOCK.get(),
      (Block)CCBlocks.NEURON_BLOCK.get(),
      (Block)CCBlocks.ROTTEN_FLESH_BLOCK.get(),
      (Block)CCBlocks.EYE_BLOCK.get(),
      (Block)CCBlocks.HEMALITE_BLOCK.get()
   );

   protected CCBlockLootTableProvider(Provider provider) {
      super(Set.of(), FeatureFlags.REGISTRY.allFlags(), provider);
   }

   protected void generate() {
      this.dropSelf((Block)CCBlocks.POLISHED_STONE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.CHARGED_THUNDERSTONE.get());
      this.dropSelf((Block)CCBlocks.THUNDERSTONE.get());
      this.dropSelf((Block)CCBlocks.THUNDERSTONE_STAIRS.get());
      this.add((Block)CCBlocks.THUNDERSTONE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.THUNDERSTONE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.THUNDERSTONE_WALL.get());
      this.dropSelf((Block)CCBlocks.POLISHED_THUNDERSTONE.get());
      this.dropSelf((Block)CCBlocks.POLISHED_THUNDERSTONE_STAIRS.get());
      this.add((Block)CCBlocks.POLISHED_THUNDERSTONE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.POLISHED_THUNDERSTONE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.POLISHED_THUNDERSTONE_WALL.get());
      this.dropSelf((Block)CCBlocks.CHISELED_THUNDERSTONE.get());
      this.dropSelf((Block)CCBlocks.CHISELED_THUNDERSTONE_STAIRS.get());
      this.add((Block)CCBlocks.CHISELED_THUNDERSTONE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CHISELED_THUNDERSTONE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CHISELED_THUNDERSTONE_WALL.get());
      this.dropSelf((Block)CCBlocks.THUNDERSTONE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.THUNDERSTONE_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.THUNDERSTONE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.THUNDERSTONE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.THUNDERSTONE_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.PORTAL_FRAME_BLOCK.get());
      this.dropSelf((Block)CCBlocks.BISMITE.get());
      this.dropSelf((Block)CCBlocks.BISMITE_STAIRS.get());
      this.add((Block)CCBlocks.BISMITE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.BISMITE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.BISMITE_WALL.get());
      this.dropSelf((Block)CCBlocks.POLISHED_BISMITE.get());
      this.dropSelf((Block)CCBlocks.POLISHED_BISMITE_STAIRS.get());
      this.add((Block)CCBlocks.POLISHED_BISMITE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.POLISHED_BISMITE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.POLISHED_BISMITE_WALL.get());
      this.dropSelf((Block)CCBlocks.CHISELED_BISMITE.get());
      this.dropSelf((Block)CCBlocks.CHISELED_BISMITE_STAIRS.get());
      this.add((Block)CCBlocks.CHISELED_BISMITE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CHISELED_BISMITE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CHISELED_BISMITE_WALL.get());
      this.dropSelf((Block)CCBlocks.BISMITE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.BISMITE_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.BISMITE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.BISMITE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.BISMITE_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.CRACKED_BISMITE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.CRACKED_BISMITE_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.CRACKED_BISMITE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CRACKED_BISMITE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CRACKED_BISMITE_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.RAINBOW_BISMUTH.get());
      this.dropSelf((Block)CCBlocks.RAINBOW_BISMUTH_STAIRS.get());
      this.add((Block)CCBlocks.RAINBOW_BISMUTH_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.RAINBOW_BISMUTH_SLAB.get()));
      this.dropSelf((Block)CCBlocks.RAINBOW_BISMUTH_WALL.get());
      this.dropSelf((Block)CCBlocks.RAINBOW_BISMUTH_BRICKS.get());
      this.dropSelf((Block)CCBlocks.RAINBOW_BISMUTH_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.RAINBOW_BISMUTH_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.RAINBOW_BISMUTH_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.RAINBOW_BISMUTH_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.RAINBOW_BISMUTH_CRYSTAL.get());
      this.dropSelf((Block)CCBlocks.CYAN_BISMUTH.get());
      this.dropSelf((Block)CCBlocks.CYAN_BISMUTH_STAIRS.get());
      this.add((Block)CCBlocks.CYAN_BISMUTH_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CYAN_BISMUTH_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CYAN_BISMUTH_WALL.get());
      this.dropSelf((Block)CCBlocks.CYAN_BISMUTH_BRICKS.get());
      this.dropSelf((Block)CCBlocks.CYAN_BISMUTH_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.CYAN_BISMUTH_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CYAN_BISMUTH_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CYAN_BISMUTH_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.CYAN_BISMUTH_CRYSTAL.get());
      this.dropSelf((Block)CCBlocks.VIOLET_BISMUTH.get());
      this.dropSelf((Block)CCBlocks.VIOLET_BISMUTH_STAIRS.get());
      this.add((Block)CCBlocks.VIOLET_BISMUTH_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.VIOLET_BISMUTH_SLAB.get()));
      this.dropSelf((Block)CCBlocks.VIOLET_BISMUTH_WALL.get());
      this.dropSelf((Block)CCBlocks.VIOLET_BISMUTH_BRICKS.get());
      this.dropSelf((Block)CCBlocks.VIOLET_BISMUTH_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.VIOLET_BISMUTH_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.VIOLET_BISMUTH_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.VIOLET_BISMUTH_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.VIOLET_BISMUTH_CRYSTAL.get());
      this.dropSelf((Block)CCBlocks.PURPLE_BISMUTH.get());
      this.dropSelf((Block)CCBlocks.PURPLE_BISMUTH_STAIRS.get());
      this.add((Block)CCBlocks.PURPLE_BISMUTH_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.PURPLE_BISMUTH_SLAB.get()));
      this.dropSelf((Block)CCBlocks.PURPLE_BISMUTH_WALL.get());
      this.dropSelf((Block)CCBlocks.PURPLE_BISMUTH_BRICKS.get());
      this.dropSelf((Block)CCBlocks.PURPLE_BISMUTH_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.PURPLE_BISMUTH_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.PURPLE_BISMUTH_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.PURPLE_BISMUTH_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.PURPLE_BISMUTH_CRYSTAL.get());
      this.dropSelf((Block)CCBlocks.YELLOW_BISMUTH.get());
      this.dropSelf((Block)CCBlocks.YELLOW_BISMUTH_STAIRS.get());
      this.add((Block)CCBlocks.YELLOW_BISMUTH_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.YELLOW_BISMUTH_SLAB.get()));
      this.dropSelf((Block)CCBlocks.YELLOW_BISMUTH_WALL.get());
      this.dropSelf((Block)CCBlocks.YELLOW_BISMUTH_BRICKS.get());
      this.dropSelf((Block)CCBlocks.YELLOW_BISMUTH_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.YELLOW_BISMUTH_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.YELLOW_BISMUTH_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.YELLOW_BISMUTH_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.YELLOW_BISMUTH_CRYSTAL.get());
      this.dropSelf((Block)CCBlocks.ALVEOLUS.get());
      this.dropSelf((Block)CCBlocks.ARTREE_BASE.get());
      this.dropSelf((Block)CCBlocks.ARTREE_CAPILLARY.get());
      this.dropSelf((Block)CCBlocks.ARTREE_VEIN.get());
      this.dropSelf((Block)CCBlocks.AXON.get());
      this.dropSelf((Block)CCBlocks.BRONCHUS.get());
      this.dropSelf((Block)CCBlocks.BRONCHUS_PLANKS.get());
      this.dropSelf((Block)CCBlocks.BRONCHUS_STAIRS.get());
      this.add((Block)CCBlocks.BRONCHUS_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.BRONCHUS_SLAB.get()));
      this.dropSelf((Block)CCBlocks.BRONCHUS_FENCE.get());
      this.dropSelf((Block)CCBlocks.BRONCHUS_FENCE_GATE.get());
      this.dropSelf((Block)CCBlocks.BRONCHUS_BUTTON.get());
      this.dropSelf((Block)CCBlocks.BRONCHUS_PRESSURE_PLATE.get());
      this.dropSelf((Block)CCBlocks.BRONCHUS_TRAPDOOR.get());
      this.add((Block)CCBlocks.BRONCHUS_DOOR.get(), block -> this.createDoorTable((Block)CCBlocks.BRONCHUS_DOOR.get()));
      this.dropSelf((Block)CCBlocks.CRUSTONE.get());
      this.dropSelf((Block)CCBlocks.CRUSTONE_STAIRS.get());
      this.add((Block)CCBlocks.CRUSTONE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CRUSTONE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CRUSTONE_WALL.get());
      this.dropSelf((Block)CCBlocks.POLISHED_CRUSTONE.get());
      this.dropSelf((Block)CCBlocks.POLISHED_CRUSTONE_STAIRS.get());
      this.add((Block)CCBlocks.POLISHED_CRUSTONE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.POLISHED_CRUSTONE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.POLISHED_CRUSTONE_WALL.get());
      this.dropSelf((Block)CCBlocks.CHISELED_CRUSTONE.get());
      this.dropSelf((Block)CCBlocks.CHISELED_CRUSTONE_STAIRS.get());
      this.add((Block)CCBlocks.CHISELED_CRUSTONE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CHISELED_CRUSTONE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CHISELED_CRUSTONE_WALL.get());
      this.dropSelf((Block)CCBlocks.CRUSTONE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.CRUSTONE_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.CRUSTONE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CRUSTONE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CRUSTONE_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.CRACKED_CRUSTONE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.CRACKED_CRUSTONE_BRICK_STAIRS.get());
      this.add((Block)CCBlocks.CRACKED_CRUSTONE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CRACKED_CRUSTONE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CRACKED_CRUSTONE_BRICK_WALL.get());
      this.dropSelf((Block)CCBlocks.FLESH_BLOCK.get());
      this.dropSelf((Block)CCBlocks.HANGING_VEINS.get());
      this.dropSelf((Block)CCBlocks.MUSCLE_BLOCK.get());
      this.dropSelf((Block)CCBlocks.NEURON_TORCH.get());
      this.dropOther((Block)CCBlocks.NEURON_TORCH_WALL.get(), (ItemLike)CCBlocks.NEURON_TORCH.get());
      this.dropSelf((Block)CCBlocks.PLAYER_SENSOR.get());
      this.dropSelf((Block)CCBlocks.SKIN_LAYER.get());
      this.dropSelf((Block)CCBlocks.TENDON_BLOCK.get());
      this.add((Block)CCBlocks.VEINS.get(), block -> createShearsOnlyDrop((ItemLike)CCBlocks.VEINS.get()));
      this.add((Block)CCBlocks.VILLI.get(), block -> createShearsOnlyDrop((ItemLike)CCBlocks.VILLI.get()));
      this.add((Block)CCBlocks.TALL_VILLI.get(), block -> this.createTallShearsOnlyDrop((Block)CCBlocks.TALL_VILLI.get()));
      this.dropSelf((Block)CCBlocks.AURUM.get());
      this.dropSelf((Block)CCBlocks.AURUM_STAIRS.get());
      this.dropSelf((Block)CCBlocks.AURUM_WALL.get());
      this.add((Block)CCBlocks.AURUM_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.AURUM_SLAB.get()));
      this.dropSelf((Block)CCBlocks.HOLY_LIGHT_BLOCK.get());
      this.dropSelf((Block)CCBlocks.CLOUD_BLOCK.get());
      this.dropSelf((Block)CCBlocks.DENSE_CLOUDS.get());
      this.dropSelf((Block)CCBlocks.HOLY_BEACON.get());
      this.dropSelf((Block)CCBlocks.HOLY_MARBLE.get());
      this.dropSelf((Block)CCBlocks.HOLY_MARBLE_STAIRS.get());
      this.dropSelf((Block)CCBlocks.HOLY_MARBLE_WALL.get());
      this.add((Block)CCBlocks.HOLY_MARBLE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.HOLY_MARBLE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.POLISHED_HOLY_MARBLE.get());
      this.dropSelf((Block)CCBlocks.POLISHED_HOLY_MARBLE_STAIRS.get());
      this.dropSelf((Block)CCBlocks.POLISHED_HOLY_MARBLE_WALL.get());
      this.add((Block)CCBlocks.POLISHED_HOLY_MARBLE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.POLISHED_HOLY_MARBLE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CHISELED_HOLY_MARBLE.get());
      this.dropSelf((Block)CCBlocks.CHISELED_HOLY_MARBLE_STAIRS.get());
      this.dropSelf((Block)CCBlocks.CHISELED_HOLY_MARBLE_WALL.get());
      this.add((Block)CCBlocks.CHISELED_HOLY_MARBLE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CHISELED_HOLY_MARBLE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.HOLY_MARBLE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.HOLY_MARBLE_BRICK_STAIRS.get());
      this.dropSelf((Block)CCBlocks.HOLY_MARBLE_BRICK_WALL.get());
      this.add((Block)CCBlocks.HOLY_MARBLE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.HOLY_MARBLE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CRACKED_HOLY_MARBLE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.CRACKED_HOLY_MARBLE_BRICK_STAIRS.get());
      this.dropSelf((Block)CCBlocks.CRACKED_HOLY_MARBLE_BRICK_WALL.get());
      this.add((Block)CCBlocks.CRACKED_HOLY_MARBLE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CRACKED_HOLY_MARBLE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.HOLY_MARBLE_PILLAR.get());
      this.dropSelf((Block)CCBlocks.PUMICE.get());
      this.dropSelf((Block)CCBlocks.PUMICE_STAIRS.get());
      this.dropSelf((Block)CCBlocks.PUMICE_WALL.get());
      this.add((Block)CCBlocks.PUMICE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.PUMICE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.POLISHED_PUMICE.get());
      this.dropSelf((Block)CCBlocks.POLISHED_PUMICE_STAIRS.get());
      this.dropSelf((Block)CCBlocks.POLISHED_PUMICE_WALL.get());
      this.add((Block)CCBlocks.POLISHED_PUMICE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.POLISHED_PUMICE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CHISELED_PUMICE.get());
      this.dropSelf((Block)CCBlocks.CHISELED_PUMICE_STAIRS.get());
      this.dropSelf((Block)CCBlocks.CHISELED_PUMICE_WALL.get());
      this.add((Block)CCBlocks.CHISELED_PUMICE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CHISELED_PUMICE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.PUMICE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.PUMICE_BRICK_STAIRS.get());
      this.dropSelf((Block)CCBlocks.PUMICE_BRICK_WALL.get());
      this.add((Block)CCBlocks.PUMICE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.PUMICE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.CRACKED_PUMICE_BRICKS.get());
      this.dropSelf((Block)CCBlocks.CRACKED_PUMICE_BRICK_STAIRS.get());
      this.dropSelf((Block)CCBlocks.CRACKED_PUMICE_BRICK_WALL.get());
      this.add((Block)CCBlocks.CRACKED_PUMICE_BRICK_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.CRACKED_PUMICE_BRICK_SLAB.get()));
      this.dropSelf((Block)CCBlocks.PYRITE.get());
      this.dropSelf((Block)CCBlocks.PYRITE_STAIRS.get());
      this.dropSelf((Block)CCBlocks.PYRITE_WALL.get());
      this.add((Block)CCBlocks.PYRITE_SLAB.get(), block -> this.createSlabItemTable((Block)CCBlocks.PYRITE_SLAB.get()));
      this.dropSelf((Block)CCBlocks.SULPHURIC_SOIL.get());
      this.dropSelf((Block)CCBlocks.VERMILION_SALT_DEPOSIT.get());
      this.dropSelf((Block)CCBlocks.RED_SALT_DEPOSIT.get());
      this.dropSelf((Block)CCBlocks.ORANGE_SALT_DEPOSIT.get());
      this.dropSelf((Block)CCBlocks.YELLOW_SALT_DEPOSIT.get());
      this.dropSelf((Block)CCBlocks.GREEN_SALT_DEPOSIT.get());
      this.dropSelf((Block)CCBlocks.VERMILION_BRINE_VENT_BASE.get());
      this.dropSelf((Block)CCBlocks.VERMILION_BRINE_VENT_TOP.get());
      this.dropSelf((Block)CCBlocks.YELLOW_BRINE_VENT_BASE.get());
      this.dropSelf((Block)CCBlocks.YELLOW_BRINE_VENT_TOP.get());
      this.dropSelf((Block)CCBlocks.SALT_FORMATION.get());
      this.add((Block)CCBlocks.TALL_SALT_FORMATION.get(), block -> this.createDoorTable((Block)CCBlocks.TALL_SALT_FORMATION.get()));
      this.dropSelf((Block)CCBlocks.PYRITE_CHUNK.get());
      this.dropSelf((Block)CCBlocks.SULPHUR_CRYSTAL.get());
      this.dropSelf((Block)CCBlocks.SMALL_SULPHUR_CLUSTER.get());
      this.dropSelf((Block)CCBlocks.SULPHUR_POWDER.get());
      this.dropSelf((Block)CCBlocks.SULPHUR_DUST_LAYER.get());
      this.dropSelf((Block)CCBlocks.VOLCANITE_BLOCK.get());
   }

   protected Builder createTallShearsOnlyDrop(Block block) {
      return LootTable.lootTable()
         .withPool(
            LootPool.lootPool()
               .setRolls(ConstantValue.exactly(1.0F))
               .when(
                  LootItemBlockStatePropertyCondition.hasBlockStateProperties(block)
                     .setProperties(
                        net.minecraft.advancements.critereon.StatePropertiesPredicate.Builder.properties()
                           .hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER)
                     )
               )
               .when(MatchTool.toolMatches(net.minecraft.advancements.critereon.ItemPredicate.Builder.item().of(new ItemLike[]{Items.SHEARS})))
               .add(LootItem.lootTableItem(block))
         );
   }

   protected Builder createMultipleOreDrops(Block pBlock, Item item, float minDrops, float maxDrops) {
      RegistryLookup<Enchantment> registrylookup = this.registries.lookupOrThrow(Registries.ENCHANTMENT);
      return this.createSilkTouchDispatchTable(
         pBlock,
         (net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer.Builder)this.applyExplosionDecay(
            pBlock,
            LootItem.lootTableItem(item)
               .apply(SetItemCountFunction.setCount(UniformGenerator.between(minDrops, maxDrops)))
               .apply(ApplyBonusCount.addOreBonusCount(registrylookup.getOrThrow(Enchantments.FORTUNE)))
         )
      );
   }

   protected Iterable<Block> getKnownBlocks() {
      return CCBlocks.BLOCKS.getEntries().stream().<Block>map(Holder::value).filter(block -> !EXCLUDED_LOOT_BLOCKS.contains(block))::iterator;
   }
}
