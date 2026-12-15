package dev.minezinho.ward.crystal;

import dev.minezinho.ward.WardMod;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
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
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, WardMod.MOD_ID);
    public static final java.util.function.Supplier<Feature<NoneFeatureConfiguration>> CLUSTER_FEATURE =
            FEATURES.register("arcane_crystal_clusters", ArcaneCrystalClusterFeature::new);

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
    public static final DeferredBlock<ArcaneCrystalClusterBlock> SMALL_CLUSTER = cluster("small_arcane_crystal_cluster", 0);
    public static final DeferredBlock<ArcaneCrystalClusterBlock> MEDIUM_CLUSTER = cluster("medium_arcane_crystal_cluster", 1);
    public static final DeferredBlock<ArcaneCrystalClusterBlock> LARGE_CLUSTER = cluster("large_arcane_crystal_cluster", 2);
    public static final DeferredItem<BlockItem> SMALL_CLUSTER_ITEM = ITEMS.registerSimpleBlockItem(SMALL_CLUSTER);
    public static final DeferredItem<BlockItem> MEDIUM_CLUSTER_ITEM = ITEMS.registerSimpleBlockItem(MEDIUM_CLUSTER);
    public static final DeferredItem<BlockItem> LARGE_CLUSTER_ITEM = ITEMS.registerSimpleBlockItem(LARGE_CLUSTER);

    private static DeferredBlock<ArcaneCrystalClusterBlock> cluster(String name, int size) {
        return BLOCKS.register(name, () -> new ArcaneCrystalClusterBlock(size, BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_CYAN).strength(1.8f + size * .6f, 3)
                .requiresCorrectToolForDrops().sound(SoundType.AMETHYST_CLUSTER)
                .noOcclusion().lightLevel(state -> 6 + size * 3)));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        FEATURES.register(bus);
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
                event.accept(SMALL_CLUSTER_ITEM);
                event.accept(MEDIUM_CLUSTER_ITEM);
                event.accept(LARGE_CLUSTER_ITEM);
            }
        });
    }

    private WardCrystals() {}
}
