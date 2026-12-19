package dev.minezinho.ward.crystal;

import dev.minezinho.ward.WardMod;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Native ores; generation is data-driven and only runs while new chunks are decorated. */
public final class WardCrystals {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(WardMod.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(WardMod.MOD_ID);

    public static final DeferredItem<Item> SHARD = ITEMS.registerSimpleItem("arcane_crystal_shard", new Item.Properties().rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> CRYSTAL = ITEMS.registerSimpleItem("arcane_crystal", new Item.Properties().rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> STONE_TOTEM = ITEMS.registerSimpleItem("stone_totem", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> DEFENSE_CRYSTAL = ITEMS.registerSimpleItem("defense_crystal", new Item.Properties().rarity(Rarity.RARE));
    public static final DeferredBlock<DropExperienceBlock> ORE = BLOCKS.register("arcane_crystal_ore", () ->
            new DropExperienceBlock(UniformInt.of(3, 7), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE).strength(3, 3).requiresCorrectToolForDrops().sound(SoundType.STONE)));
    public static final DeferredBlock<DropExperienceBlock> DEEPSLATE_ORE = BLOCKS.register("deepslate_arcane_crystal_ore", () ->
            new DropExperienceBlock(UniformInt.of(3, 7), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE).strength(4.5f, 3).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE)));
    public static final DeferredItem<BlockItem> ORE_ITEM = ITEMS.registerSimpleBlockItem(ORE);
    public static final DeferredItem<BlockItem> DEEPSLATE_ORE_ITEM = ITEMS.registerSimpleBlockItem(DEEPSLATE_ORE);

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
                event.accept(SHARD);
                event.accept(CRYSTAL);
                event.accept(STONE_TOTEM);
                event.accept(DEFENSE_CRYSTAL);
            }
            if (event.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) {
                event.accept(ORE_ITEM);
                event.accept(DEEPSLATE_ORE_ITEM);
            }
        });
    }

    private WardCrystals() {}
}
