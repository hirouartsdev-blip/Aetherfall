package dev.arcanum.irons.robes.recipe;

import dev.arcanum.irons.robes.MageRobesModule;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MageRobesRecipes {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MageRobesModule.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<RobeLayerDyeRecipe>> ROBE_LAYER_DYE =
            SERIALIZERS.register("robe_layer_dye", () -> new SimpleCraftingRecipeSerializer<>(RobeLayerDyeRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<WizardRobeConversionRecipe>> WIZARD_ROBE_CONVERSION =
            SERIALIZERS.register("wizard_robe_conversion", () -> new SimpleCraftingRecipeSerializer<>(WizardRobeConversionRecipe::new));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ElementalRobeAttunementRecipe>> ELEMENTAL_ROBE_ATTUNEMENT =
            SERIALIZERS.register("elemental_robe_attunement", ElementalRobeAttunementRecipe.Serializer::new);

    public static void register(IEventBus modBus) {
        SERIALIZERS.register(modBus);
    }

    private MageRobesRecipes() { }
}
