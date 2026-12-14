package dev.arcanum.irons.robes.recipe;

import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.item.MageRobeArmorItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** One dye and one robe: beside dyes cloth, directly below dyes details, directly above dyes accessories. */
public final class RobeLayerDyeRecipe extends CustomRecipe {
    public RobeLayerDyeRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return find(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        Match match = find(input);
        if (match == null) return ItemStack.EMPTY;

        int tint = ((DyeItem) match.dye().getItem()).getDyeColor().getTextureDiffuseColor();
        return RobeStackTint.copyWithTint(match.robe(), switch (match.layer()) {
            case MAIN -> MageRobesComponents.MAIN_TINT.get();
            case DETAIL -> MageRobesComponents.DETAIL_TINT.get();
            case ACCESSORY -> MageRobesComponents.ACCESSORY_TINT.get();
        }, tint);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2 && (width > 1 || height > 1);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return MageRobesRecipes.ROBE_LAYER_DYE.get();
    }

    private static Match find(CraftingInput input) {
        int robeIndex = -1;
        int dyeIndex = -1;
        int robeCount = 0;
        int dyeCount = 0;
        int otherCount = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof MageRobeArmorItem) {
                robeCount++;
                robeIndex = i;
            } else if (stack.getItem() instanceof DyeItem) {
                dyeCount++;
                dyeIndex = i;
            } else {
                otherCount++;
            }
        }
        if (!hasUnambiguousIngredients(robeCount, dyeCount, otherCount)) return null;

        Layer layer = classifyPlacement(input.width(), robeIndex, dyeIndex);
        return layer == null ? null : new Match(input.getItem(robeIndex), input.getItem(dyeIndex), layer);
    }

    static boolean hasUnambiguousIngredients(int robeCount, int dyeCount, int otherCount) {
        return robeCount == 1 && dyeCount == 1 && otherCount == 0;
    }

    static Layer classifyPlacement(int width, int robeIndex, int dyeIndex) {
        if (width < 1 || robeIndex < 0 || dyeIndex < 0) return null;
        int robeX = robeIndex % width;
        int robeY = robeIndex / width;
        int dyeX = dyeIndex % width;
        int dyeY = dyeIndex / width;
        if (dyeY == robeY && Math.abs(dyeX - robeX) == 1) return Layer.MAIN;
        if (dyeX == robeX && dyeY == robeY + 1) return Layer.DETAIL;
        if (dyeX == robeX && dyeY == robeY - 1) return Layer.ACCESSORY;
        return null;
    }

    enum Layer { MAIN, DETAIL, ACCESSORY }
    private record Match(ItemStack robe, ItemStack dye, Layer layer) { }
}
