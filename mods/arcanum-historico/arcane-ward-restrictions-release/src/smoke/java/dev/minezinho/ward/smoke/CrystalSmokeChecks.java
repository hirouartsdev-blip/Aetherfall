package dev.minezinho.ward.smoke;

import com.mojang.serialization.JsonOps;
import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.WardMod;
import dev.minezinho.ward.crystal.WardCrystals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.neoforged.neoforge.common.world.BiomeModifiers;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Actual datapack decoding, mining drops and feature execution in the isolated developer server. */
public final class CrystalSmokeChecks {
    private static int assertions;

    public static int run(ServerLevel level) {
        assertions = 0;
        require(BuiltInRegistries.ITEM.get(id("arcane_crystal")) == WardCrystals.CRYSTAL.get(), "crystal item registered");
        require(BuiltInRegistries.ITEM.get(id("arcane_crystal_shard")) == WardCrystals.SHARD.get(), "crystal fragment item registered");
        var configured = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .getHolderOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE, id("arcane_crystal_ore"))).value();
        var placed = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE)
                .getHolderOrThrow(ResourceKey.create(Registries.PLACED_FEATURE, id("arcane_crystal_ore")));
        require(configured.feature() == Feature.ORE && configured.config() instanceof OreConfiguration, "ore configured feature decoded");
        OreConfiguration ore = (OreConfiguration) configured.config();
        require(ore.size == 3 && ore.discardChanceOnAirExposure == 0, "small rare veins may remain visible on cave walls");
        require(ore.targetStates.size() == 2 && ore.targetStates.get(0).state.is(WardCrystals.ORE.get())
                && ore.targetStates.get(1).state.is(WardCrystals.DEEPSLATE_ORE.get()), "both ore variants are generation targets");
        require(ore.targetStates.get(0).target.test(Blocks.STONE.defaultBlockState(), RandomSource.create(1))
                && ore.targetStates.get(1).target.test(Blocks.DEEPSLATE.defaultBlockState(), RandomSource.create(1)), "native stone and deepslate replacement tags decoded");
        require(placed.value().feature().value() == configured, "placed feature references registered configured feature");
        require(placed.value().placement().size() == 4, "ore uses four standard placement modifiers");
        var rarity = PlacementModifier.CODEC.encodeStart(JsonOps.INSTANCE, placed.value().placement().get(0)).getOrThrow().getAsJsonObject();
        require(placed.value().placement().get(0).type() == PlacementModifierType.RARITY_FILTER
                && rarity.get("chance").getAsInt() == 8, "ore attempts once per eight chunks on average");
        var height = PlacementModifier.CODEC.encodeStart(JsonOps.INSTANCE, placed.value().placement().get(2)).getOrThrow()
                .getAsJsonObject().getAsJsonObject("height");
        require(height.getAsJsonObject("min_inclusive").get("absolute").getAsInt() == -56
                && height.getAsJsonObject("max_inclusive").get("absolute").getAsInt() == -8, "ore stays in the deep cave height band");
        var modifier = level.registryAccess().registryOrThrow(NeoForgeRegistries.Keys.BIOME_MODIFIERS)
                .getHolderOrThrow(ResourceKey.create(NeoForgeRegistries.Keys.BIOME_MODIFIERS, id("add_arcane_crystal_ore"))).value();
        require(modifier instanceof BiomeModifiers.AddFeaturesBiomeModifier, "NeoForge biome modifier decoded");
        var add = (BiomeModifiers.AddFeaturesBiomeModifier) modifier;
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        var plains = biomes.getHolderOrThrow(Biomes.PLAINS);
        var caves = biomes.getHolderOrThrow(Biomes.DRIPSTONE_CAVES);
        require(add.biomes().contains(plains) && add.biomes().contains(caves)
                && !add.biomes().contains(biomes.getHolderOrThrow(Biomes.NETHER_WASTES))
                && !add.biomes().contains(biomes.getHolderOrThrow(Biomes.THE_END)), "generation targets overworld surface and cave biomes only");
        require(add.features().contains(placed) && add.step() == GenerationStep.Decoration.UNDERGROUND_ORES, "modifier adds this ore in the ore decoration stage");
        require(plains.value().getGenerationSettings().features().get(GenerationStep.Decoration.UNDERGROUND_ORES.ordinal()).contains(placed),
                "live overworld biome actually contains the injected placed feature");

        ItemStack iron = new ItemStack(Items.IRON_PICKAXE);
        ItemStack stone = new ItemStack(Items.STONE_PICKAXE);
        ItemStack silk = iron.copy(), fortune = iron.copy();
        var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        silk.enchant(enchantments.getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        fortune.enchant(enchantments.getHolderOrThrow(Enchantments.FORTUNE), 3);
        for (var block : new Block[] {WardCrystals.ORE.get(), WardCrystals.DEEPSLATE_ORE.get()}) {
            BlockState state = block.defaultBlockState();
            BlockPos lootPos = new BlockPos(32, 180, 32);
            require(state.is(BlockTags.MINEABLE_WITH_PICKAXE) && state.is(BlockTags.NEEDS_IRON_TOOL), "ore has both native mining tags");
            require(iron.isCorrectToolForDrops(state) && !stone.isCorrectToolForDrops(state), "iron pickaxe harvests; stone pickaxe does not");
            var normal = Block.getDrops(state, level, lootPos, null, null, iron);
            require(normal.size() == 1 && normal.getFirst().is(WardCrystals.SHARD.get()) && normal.getFirst().getCount() == 1,
                    "normal mining drops one arcane crystal fragment through loaded loot table");
            var silkDrops = Block.getDrops(state, level, lootPos, null, null, silk);
            require(silkDrops.size() == 1 && silkDrops.getFirst().is(block.asItem()), "silk touch preserves the correct ore variant");
            boolean increased = false;
            for (int i = 0; i < 32; i++) {
                var drops = Block.getDrops(state, level, lootPos, null, null, fortune);
                require(drops.size() == 1 && drops.getFirst().is(WardCrystals.SHARD.get())
                        && drops.getFirst().getCount() >= 1 && drops.getFirst().getCount() <= 4, "fortune III produces between one and four fragments");
                increased |= drops.getFirst().getCount() > 1;
                int xp = block.getExpDrop(state, level, lootPos, null, null, iron);
                require(xp >= 3 && xp <= 7, "ore mining grants native three-to-seven XP");
            }
            require(increased, "fortune III can increase fragment yield");
        }
        verifyPlacement(level, configured);
        verifyCrafting(level);
        return assertions;
    }

    private static void verifyCrafting(ServerLevel level) {
        List<ItemStack> crystalGrid = new ArrayList<>();
        for (int i = 0; i < 9; i++) crystalGrid.add(new ItemStack(WardCrystals.SHARD.get()));
        CraftingRecipe crystal = craft(level, "arcane_crystal", 3, 3, crystalGrid, WardCrystals.CRYSTAL.get());
        require(crystal.getIngredients().size() == 9 && ingredientCount(crystal, WardCrystals.SHARD.get()) == 9,
                "whole crystal requires exactly nine fragments across the full crafting table");
        List<ItemStack> onlyEight = new ArrayList<>(crystalGrid);
        onlyEight.set(4, ItemStack.EMPTY);
        require(!crystal.matches(CraftingInput.of(3, 3, onlyEight), level), "eight fragments cannot create a whole crystal");
        require(!crystal.matches(CraftingInput.of(1, 1, List.of(new ItemStack(WardCrystals.SHARD.get(), 9))), level),
                "nine stacked fragments in one slot cannot bypass the three-by-three recipe");
        ResourceLocation essenceId = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "arcane_essence");
        require(BuiltInRegistries.ITEM.containsKey(essenceId), "defense crystal ingredient is a real registered Iron arcane essence item");
        Item essence = BuiltInRegistries.ITEM.get(essenceId);
        Item bricks = Items.POLISHED_BLACKSTONE_BRICKS, stone = Items.POLISHED_DEEPSLATE;
        List<ItemStack> frameGrid = List.of(new ItemStack(bricks), new ItemStack(bricks), new ItemStack(bricks),
                new ItemStack(bricks), ItemStack.EMPTY, new ItemStack(bricks),
                new ItemStack(stone), new ItemStack(stone), new ItemStack(stone));
        CraftingRecipe frame = craft(level, "stone_totem", 3, 3, frameGrid, WardCrystals.STONE_TOTEM.get());
        require(ingredientCount(frame, bricks) == 5 && ingredientCount(frame, stone) == 3,
                "stone frame requires exactly five bricks and three polished deepslate blocks");
        List<ItemStack> defenseGrid = List.of(new ItemStack(essence), new ItemStack(Items.ENDER_PEARL), new ItemStack(essence),
                new ItemStack(Items.ENDER_PEARL), new ItemStack(WardCrystals.CRYSTAL.get()), new ItemStack(Items.ENDER_PEARL),
                new ItemStack(essence), new ItemStack(Items.ENDER_PEARL), new ItemStack(essence));
        CraftingRecipe defense = craft(level, "defense_crystal", 3, 3, defenseGrid, WardCrystals.DEFENSE_CRYSTAL.get());
        require(ingredientCount(defense, essence) == 4 && ingredientCount(defense, Items.ENDER_PEARL) == 4
                && ingredientCount(defense, WardCrystals.CRYSTAL.get()) == 1,
                "defense refinement consumes one assembled whole crystal, four pearls, and four Iron arcane essences");
        List<ItemStack> wrongCenter = new ArrayList<>(defenseGrid);
        wrongCenter.set(4, new ItemStack(WardCrystals.SHARD.get()));
        require(!defense.matches(CraftingInput.of(3, 3, wrongCenter), level), "mined fragment cannot bypass whole crystal assembly");
        wrongCenter.set(4, new ItemStack(Items.AMETHYST_SHARD));
        require(!defense.matches(CraftingInput.of(3, 3, wrongCenter), level), "amethyst cannot replace the rare mined crystal");
        List<ItemStack> wrongPearl = new ArrayList<>(defenseGrid);
        wrongPearl.set(1, new ItemStack(Items.IRON_INGOT));
        require(!defense.matches(CraftingInput.of(3, 3, wrongPearl), level), "refinement rejects an incorrect pearl ingredient");
        List<ItemStack> wrongEssence = new ArrayList<>(defenseGrid);
        wrongEssence.set(0, new ItemStack(Items.BLAZE_POWDER));
        require(!defense.matches(CraftingInput.of(3, 3, wrongEssence), level), "refinement requires actual Iron arcane essence");
        CraftingRecipe finalTotem = craft(level, "totem", 2, 1,
                List.of(new ItemStack(WardCrystals.STONE_TOTEM.get()), new ItemStack(WardCrystals.DEFENSE_CRYSTAL.get())),
                WardBlocks.TOTEM_ITEM.get());
        require(finalTotem.getIngredients().size() == 2 && ingredientCount(finalTotem, WardCrystals.STONE_TOTEM.get()) == 1
                && ingredientCount(finalTotem, WardCrystals.DEFENSE_CRYSTAL.get()) == 1,
                "final assembly requires exactly one stone frame and one refined defense crystal");
        require(finalTotem.matches(CraftingInput.of(2, 1,
                        List.of(new ItemStack(WardCrystals.DEFENSE_CRYSTAL.get()), new ItemStack(WardCrystals.STONE_TOTEM.get()))), level),
                "final assembly is shapeless and accepts the two components in either order");
        require(!finalTotem.matches(CraftingInput.of(2, 1,
                        List.of(new ItemStack(WardCrystals.STONE_TOTEM.get()), new ItemStack(WardCrystals.CRYSTAL.get()))), level),
                "whole crystal cannot bypass the defense refinement stage");
        require(!finalTotem.matches(CraftingInput.of(2, 1,
                        List.of(new ItemStack(WardCrystals.STONE_TOTEM.get()), new ItemStack(WardCrystals.SHARD.get()))), level),
                "mined fragment cannot bypass either whole crystal assembly or defense refinement");
        require(!finalTotem.matches(CraftingInput.of(3, 3, List.of(
                        new ItemStack(bricks), new ItemStack(WardCrystals.CRYSTAL.get()), new ItemStack(bricks),
                        new ItemStack(Items.CRYING_OBSIDIAN), new ItemStack(Items.ENDER_PEARL), new ItemStack(Items.CRYING_OBSIDIAN),
                        new ItemStack(stone), new ItemStack(stone), new ItemStack(stone))), level),
                "the previous direct stone-and-raw-crystal crafting shortcut no longer works");
        require(level.getServer().getAdvancements().get(id("recipes/arcane_crystal")) != null
                && level.getServer().getAdvancements().get(id("recipes/stone_totem")) != null
                && level.getServer().getAdvancements().get(id("recipes/defense_crystal")) != null
                && level.getServer().getAdvancements().get(id("recipes/totem")) != null,
                "all four recipe discovery advancements decode successfully");
    }

    private static CraftingRecipe craft(ServerLevel level, String recipeId, int width, int height, List<ItemStack> grid, Item expected) {
        CraftingInput input = CraftingInput.of(width, height, grid);
        var matched = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        require(matched.isPresent() && matched.get().id().equals(id(recipeId)), "native recipe manager matches " + recipeId);
        ItemStack result = matched.orElseThrow().value().assemble(input, level.registryAccess());
        require(result.is(expected) && result.getCount() == 1, "native recipe assembly produces one correct " + recipeId);
        return matched.orElseThrow().value();
    }

    private static long ingredientCount(CraftingRecipe recipe, Item item) {
        return recipe.getIngredients().stream().filter(ingredient -> ingredient.test(new ItemStack(item))).count();
    }

    private static void verifyPlacement(ServerLevel level, net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?, ?> feature) {
        BlockPos center = new BlockPos(32, 180, 32);
        Map<BlockPos, BlockState> original = new LinkedHashMap<>();
        for (BlockPos mutable : BlockPos.betweenClosed(center.offset(-4, -4, -4), center.offset(4, 4, 4))) {
            BlockPos pos = mutable.immutable();
            original.put(pos, level.getBlockState(pos));
        }
        try {
            for (var host : new Block[] {Blocks.STONE, Blocks.DEEPSLATE}) {
                for (BlockPos pos : original.keySet()) level.setBlock(pos, host.defaultBlockState(), 2);
                for (int attempt = 0; attempt < 64; attempt++)
                    feature.place(level, level.getChunkSource().getGenerator(), RandomSource.create(982 + attempt), center);
                var expected = host == Blocks.STONE ? WardCrystals.ORE.get() : WardCrystals.DEEPSLATE_ORE.get();
                require(original.keySet().stream().anyMatch(pos -> level.getBlockState(pos).is(expected)),
                        "decoded native feature actually places ore in " + host);
            }
        } finally {
            for (var entry : original.entrySet()) level.setBlock(entry.getKey(), entry.getValue(), 2);
        }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID, path); }
    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError("Crystal smoke: " + message);
        assertions++;
    }
    private CrystalSmokeChecks() {}
}
