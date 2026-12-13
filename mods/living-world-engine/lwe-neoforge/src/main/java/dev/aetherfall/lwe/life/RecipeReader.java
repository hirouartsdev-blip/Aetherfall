package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Converte receitas do jogo para a simulação usando só a interface comum {@link Recipe}
 * ({@code getIngredients} e {@code getResultItem}), sem depender de classes de outros mods.
 * O tipo de receita diz em que estação ela é feita.
 */
public final class RecipeReader {
    private RecipeReader() {}

    /** Estação (bloco) onde cada tipo de receita é feita. */
    public static final Map<ResourceLocation, Key> STATIONS = Map.of(
            BuiltInRegistries.RECIPE_TYPE.getKey(RecipeType.CAMPFIRE_COOKING), new Key("minecraft", "campfire"),
            BuiltInRegistries.RECIPE_TYPE.getKey(RecipeType.SMOKING), new Key("minecraft", "smoker"),
            BuiltInRegistries.RECIPE_TYPE.getKey(RecipeType.SMELTING), new Key("minecraft", "furnace"),
            BuiltInRegistries.RECIPE_TYPE.getKey(RecipeType.CRAFTING), new Key("minecraft", "crafting_table"),
            BuiltInRegistries.RECIPE_TYPE.getKey(RecipeType.STONECUTTING), new Key("minecraft", "stonecutter"),
            ResourceLocation.fromNamespaceAndPath("farmersdelight", "cooking"), new Key("farmersdelight", "cooking_pot"));

    /** A receita na forma da simulação, ou {@code null} se o tipo não é suportado ou ela é especial. */
    public static CookRecipe convert(RecipeHolder<?> holder, HolderLookup.Provider registries) {
        Recipe<?> recipe = holder.value();
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        Key station = type == null ? null : STATIONS.get(type);
        if (station == null || recipe.isSpecial()) return null;
        ItemStack out;
        try {
            out = recipe.getResultItem(registries);
        } catch (RuntimeException e) {
            return null; // receitas de outros mods que não sabem responder fora de uma bancada
        }
        if (out.isEmpty()) return null;
        Key output = ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(out.getItem()));

        // Ingredientes iguais viram um só com contagem (3 trigos = trigo ×3).
        Map<List<Key>, Integer> grouped = new LinkedHashMap<>();
        for (Ingredient ing : recipe.getIngredients()) {
            if (ing.isEmpty()) continue;
            List<Key> options = new ArrayList<>();
            for (ItemStack s : ing.getItems()) {
                Key k = ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(s.getItem()));
                if (!options.contains(k)) options.add(k);
            }
            if (options.isEmpty()) return null;
            grouped.merge(List.copyOf(options), 1, Integer::sum);
        }
        if (grouped.isEmpty()) return null;
        List<CookRecipe.Ingredient> inputs = new ArrayList<>();
        grouped.forEach((opts, n) -> inputs.add(new CookRecipe.Ingredient(opts, n)));
        return new CookRecipe(ItemCatalogs.key(holder.id()), inputs, output, out.getCount(), station);
    }

}
