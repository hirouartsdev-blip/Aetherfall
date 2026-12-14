package dev.minezinho.ward.compat.jei;

import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.WardCreativeTab;
import dev.minezinho.ward.WardMod;
import dev.minezinho.ward.crystal.WardCrystals;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IExtraIngredientRegistration;
import mezz.jei.api.registration.IIngredientAliasRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Optional JEI discovery; crafting remains in the vanilla recipe manager. */
@JeiPlugin
public final class WardJeiPlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID, "jei");
    }

    @Override
    public void registerExtraIngredients(IExtraIngredientRegistration registration) {
        registration.addExtraItemStacks(WardCreativeTab.stacks());
    }

    @Override
    public void registerIngredientAliases(IIngredientAliasRegistration registration) {
        registration.addAliases(WardBlocks.TOTEM_ITEM.get(), List.of(
                "totem de defesa", "barreira", "defense totem", "barrier"));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        // JEI already indexes the shaped/shapeless recipes, including the native spell scroll.
        registration.addItemStackInfo(WardBlocks.TOTEM_ITEM.toStack(),
                info("totem.crafting"), info("totem.mana"));
        registration.addItemStackInfo(WardCrystals.STONE_TOTEM.toStack(),
                info("stone_totem"));
        registration.addItemStackInfo(WardCrystals.DEFENSE_CRYSTAL.toStack(),
                info("defense_crystal"));
        registration.addItemStackInfo(WardCrystals.SHARD.toStack(),
                info("crystal.mining"), info("crystal.crafting"));
        registration.addItemStackInfo(List.of(
                        WardCrystals.CRYSTAL.toStack(),
                        WardCrystals.ORE_ITEM.toStack(),
                        WardCrystals.DEEPSLATE_ORE_ITEM.toStack()),
                info("crystal.location"), info("crystal.mining"), info("crystal.crafting"));
        registration.addItemStackInfo(List.of(WardCrystals.SMALL_CLUSTER_ITEM.toStack(),
                        WardCrystals.MEDIUM_CLUSTER_ITEM.toStack(), WardCrystals.LARGE_CLUSTER_ITEM.toStack()),
                info("crystal.clusters"));
    }

    private static Component info(String key) {
        return Component.translatable("jei.arcane_ward." + key);
    }
}
