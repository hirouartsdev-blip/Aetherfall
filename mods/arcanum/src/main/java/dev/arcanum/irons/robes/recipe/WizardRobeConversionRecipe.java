package dev.arcanum.irons.robes.recipe;

import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.item.MageRobePiece;
import dev.arcanum.irons.robes.item.MageRobesItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Reframes one native Wizard armor item into its neutral Arcanum student twin, preserving its stack patch. */
public final class WizardRobeConversionRecipe extends CustomRecipe {
    public WizardRobeConversionRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return find(input) >= 0;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        int sourceIndex = find(input);
        if (sourceIndex < 0) return ItemStack.EMPTY;
        ItemStack source = input.getItem(sourceIndex);
        MageRobePiece piece = MageRobesItems.pieceForIronWizardItem(source.getItem());
        ItemStack result = new ItemStack(MageRobesItems.studentItem(piece));
        result.applyComponents(source.getComponentsPatch());

        // Iron's may already have a vanilla dyed-color component; carry that appearance into the new cloth mask.
        var ironDye = source.get(DataComponents.DYED_COLOR);
        if (ironDye != null) {
            result.set(MageRobesComponents.MAIN_TINT.get(), ironDye.rgb());
        }
        return result;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 1;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return MageRobesRecipes.WIZARD_ROBE_CONVERSION.get();
    }

    private static int find(CraftingInput input) {
        int found = -1;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) continue;
            if (found >= 0 || MageRobesItems.pieceForIronWizardItem(stack.getItem()) == null) return -1;
            found = i;
        }
        return found;
    }
}
