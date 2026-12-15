package io.redspace.ironsspellbooks.datagen;

import io.redspace.ironsspellbooks.registries.BlockRegistry;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.LootTable.Builder;

public class IronLootTableProviders {
   static class Block extends BlockLootSubProvider {
      HashSet<net.minecraft.world.level.block.Block> knownBlocks = new HashSet<>();
      private static final Set<Item> EXPLOSION_RESISTANT = Stream.of(
            (net.minecraft.world.level.block.Block)BlockRegistry.MITHRIL_ORE.get(),
            (net.minecraft.world.level.block.Block)BlockRegistry.MITHRIL_ORE_DEEPSLATE.get()
         )
         .<Item>map(ItemLike::asItem)
         .collect(Collectors.toSet());

      public Block(Provider pRegistries) {
         super(EXPLOSION_RESISTANT, FeatureFlags.REGISTRY.allFlags(), pRegistries);
      }

      protected void generate() {
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.MITHRIL_ORE.get(),
            p_249875_ -> this.createOreDrop(p_249875_, (Item)ItemRegistry.RAW_MITHRIL.get())
         );
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.MITHRIL_ORE_DEEPSLATE.get(),
            p_249875_ -> this.createOreDrop(p_249875_, (Item)ItemRegistry.RAW_MITHRIL.get())
         );
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.PORTAL_FRAME.get(),
            p_249875_ -> this.createSingleItemTable((ItemLike)ItemRegistry.PORTAL_FRAME_ITEM.get())
         );
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.WISEWOOD_BOOKSHELF.get(),
            p_249875_ -> this.createSingleItemTable((ItemLike)ItemRegistry.WISEWOOD_BOOKSHELF_BLOCK_ITEM.get())
         );
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.WISEWOOD_CHISELLED_BOOKSHELF.get(),
            p_249875_ -> this.createSingleItemTable((ItemLike)ItemRegistry.WISEWOOD_CHISELED_BOOKSHELF_BLOCK_ITEM.get())
         );
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.BRAZIER_FIRE.get(),
            p_249875_ -> this.createSingleItemTable((ItemLike)ItemRegistry.BRAZIER_ITEM.get())
         );
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.BRAZIER_SOUL.get(),
            p_249875_ -> this.createSingleItemTable((ItemLike)ItemRegistry.SOUL_BRAZIER_ITEM.get())
         );
         this.add(
            (net.minecraft.world.level.block.Block)BlockRegistry.NETHER_BRICK_PILLAR.get(),
            p_249875_ -> this.createSingleItemTable((ItemLike)ItemRegistry.NETHER_BRICK_PILLAR_BLOCK_ITEM.get())
         );
      }

      protected void add(net.minecraft.world.level.block.Block pBlock, Function<net.minecraft.world.level.block.Block, Builder> pFactory) {
         this.knownBlocks.add(pBlock);
         super.add(pBlock, pFactory);
      }

      protected Iterable<net.minecraft.world.level.block.Block> getKnownBlocks() {
         return this.knownBlocks;
      }
   }
}
