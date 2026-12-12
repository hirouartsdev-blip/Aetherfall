package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.sim.economy.AnimalDef;
import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.economy.CropDef;
import dev.aetherfall.lwe.sim.economy.FoodBook;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Monta o {@link FoodBook} da simulação: lavouras e animais vêm dos arquivos de dados do Living
 * World; as receitas vêm do próprio jogo.
 *
 * <p>As receitas são lidas só pela interface comum {@link Recipe} do Minecraft
 * ({@code getIngredients} e {@code getResultItem}), sem depender de classes de outros mods. O tipo
 * de receita diz em que estação ela é feita: fogueira, defumador, fornalha, bancada e, se o
 * Farmer's Delight estiver instalado, a panela dele ({@code farmersdelight:cooking}).
 *
 * <p>Só entram receitas que dão comida e cujos ingredientes a aldeia consegue produzir: o que vem
 * das lavouras e dos animais, ou de outra receita que já entrou. Assim um bolo (que pede leite e
 * açúcar) fica de fora até existir quem produza leite e açúcar.
 */
public final class FoodBooks {
    private FoodBooks() {}

    public record Result(FoodBook book, List<String> skipped) {}

    public static Result build(List<CropDef> crops, List<AnimalDef> animals, RecipeManager recipes,
                               HolderLookup.Provider registries, ItemCatalog catalog) {
        return build(crops, animals, recipes, registries, catalog, mod -> ModList.get().isLoaded(mod));
    }

    static Result build(List<CropDef> crops, List<AnimalDef> animals, RecipeManager recipes,
                        HolderLookup.Provider registries, ItemCatalog catalog, Predicate<String> modLoaded) {
        List<String> skipped = new ArrayList<>();
        List<CropDef> okCrops = new ArrayList<>();
        for (CropDef c : crops) {
            String why = missing(c.requiresMods(), modLoaded, c.seed(), c.product());
            if (why == null) okCrops.add(c); else skipped.add("lavoura " + c.id() + ": " + why);
        }
        List<AnimalDef> okAnimals = new ArrayList<>();
        for (AnimalDef a : animals) {
            boolean entity = BuiltInRegistries.ENTITY_TYPE.containsKey(ItemCatalogs.id(a.id()));
            if (!entity) {
                skipped.add("animal " + a.id() + ": criatura não existe");
                continue;
            }
            // Ração e carne de mods ausentes são só ignoradas: a vaca continua comendo trigo.
            List<Key> feed = a.feed().stream().filter(FoodBooks::itemExists).toList();
            List<AnimalDef.Drop> meat = a.meat().stream().filter(d -> itemExists(d.item())).toList();
            if (feed.isEmpty() || meat.isEmpty()) {
                skipped.add("animal " + a.id() + ": sem ração ou sem carne existente");
                continue;
            }
            okAnimals.add(new AnimalDef(a.id(), feed, a.breedCooldownHours(), a.growUpHours(), meat,
                    a.product().filter(d -> itemExists(d.item())), a.productHours(), a.breedingStock()));
        }

        // O que a aldeia consegue ter: produto e semente das lavouras, carne e produtos dos animais.
        Set<Key> reachable = new HashSet<>();
        for (CropDef c : okCrops) { reachable.add(c.seed()); reachable.add(c.product()); }
        for (AnimalDef a : okAnimals) {
            a.meat().forEach(d -> reachable.add(d.item()));
            a.product().ifPresent(d -> reachable.add(d.item()));
        }

        List<CookRecipe> candidates = new ArrayList<>();
        for (RecipeHolder<?> holder : recipes.getRecipes()) {
            CookRecipe r = convert(holder, registries, catalog);
            if (r != null) candidates.add(r);
        }
        // Receitas que usam o resultado de outras (trigo → pão; tomate → molho → prato) entram em rodadas.
        List<CookRecipe> chosen = new ArrayList<>();
        boolean grew = true;
        while (grew) {
            grew = false;
            for (var it = candidates.iterator(); it.hasNext(); ) {
                CookRecipe r = it.next();
                boolean doable = r.inputs().stream().allMatch(in -> in.options().stream().anyMatch(reachable::contains));
                if (!doable) continue;
                chosen.add(r);
                reachable.add(r.output());
                it.remove();
                grew = true;
            }
        }
        return new Result(new FoodBook(okCrops, okAnimals, chosen), skipped);
    }

    private static CookRecipe convert(RecipeHolder<?> holder, HolderLookup.Provider registries, ItemCatalog catalog) {
        CookRecipe r = RecipeReader.convert(holder, registries);
        return r != null && catalog.nutrition(r.output()) > 0 && !r.station().path().equals("stonecutter") ? r : null;
    }

    private static String missing(List<String> mods, Predicate<String> modLoaded, Key... items) {
        for (String m : mods) if (!modLoaded.test(m)) return "mod " + m + " não instalado";
        for (Key k : items) if (!itemExists(k)) return "item " + k + " não existe";
        return null;
    }

    private static boolean itemExists(Key k) {
        return BuiltInRegistries.ITEM.containsKey(ItemCatalogs.id(k));
    }
}
