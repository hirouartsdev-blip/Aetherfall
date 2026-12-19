package dev.minezinho.ward.jeismoke;

import com.mojang.logging.LogUtils;
import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.crystal.WardCrystals;
import dev.minezinho.ward.spell.WardSpells;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Runs only in the separate developer client, never in the user's installed Minecraft. */
@Mod(value = "arcane_ward_jei_smoke", dist = Dist.CLIENT)
public final class WardJeiSmokeMod {
    private static final Logger LOG = LogUtils.getLogger();
    static volatile IJeiRuntime runtime;
    private final long started = System.nanoTime();
    private boolean hidden, ran;
    private String lastScreen;
    private int readyTicks, assertions;

    public WardJeiSmokeMod() { NeoForge.EVENT_BUS.addListener(this::tick); }

    private void tick(ClientTickEvent.Post event) {
        if (ran || !Boolean.getBoolean("arcane_ward.jei.selftest")) return;
        Minecraft minecraft = Minecraft.getInstance();
        String screenName = minecraft.screen == null ? "none" : minecraft.screen.getClass().getName();
        if (!screenName.equals(lastScreen)) {
            lastScreen = screenName;
            LOG.info("[ARCANE_WARD_JEI_SMOKE] Screen {}", screenName);
        }
        if (minecraft.gameDirectory.toPath().toAbsolutePath().normalize().getFileName().toString().equals("run-jei-client")
                && minecraft.screen instanceof BackupConfirmScreen backup) {
            try {
                var listener = BackupConfirmScreen.class.getDeclaredField("onProceed");
                listener.setAccessible(true);
                LOG.info("[ARCANE_WARD_JEI_SMOKE] Continuing copied developer world after its backup warning");
                ((BackupConfirmScreen.Listener) listener.get(backup)).proceed(true, false);
            } catch (Throwable error) { finish(minecraft, error); }
            return;
        }
        if (!hidden && Boolean.getBoolean("arcane_ward.jei.hide")) {
            hidden = true;
            GLFW.glfwHideWindow(minecraft.getWindow().getWindow());
        }
        if (System.nanoTime() - started > 600_000_000_000L) {
            finish(minecraft, new AssertionError("JEI/world initialization timed out"));
            return;
        }
        IJeiRuntime current = runtime;
        if (current == null || minecraft.level == null || minecraft.player == null) { readyTicks = 0; return; }
        if (++readyTicks < 20) return;
        ran = true;
        Throwable failure = null;
        try { validate(minecraft, current); } catch (Throwable error) { failure = error; }
        finish(minecraft, failure);
    }

    private void finish(Minecraft minecraft, Throwable failure) {
        ran = true;
        if (failure == null) LOG.info("[ARCANE_WARD_JEI_SMOKE] PASS {} assertions", assertions);
        else LOG.error("[ARCANE_WARD_JEI_SMOKE] FAIL after {} assertions", assertions, failure);
        minecraft.stop();
    }

    private void validate(Minecraft minecraft, IJeiRuntime jei) {
        IRecipeManager manager = jei.getRecipeManager();
        IFocusFactory focuses = jei.getJeiHelpers().getFocusFactory();
        var ingredients = jei.getIngredientManager();
        Collection<ItemStack> allItems = ingredients.getAllIngredients(VanillaTypes.ITEM_STACK);
        List<Item> wardItems = List.of(WardBlocks.TOTEM_ITEM.get(), WardCrystals.STONE_TOTEM.get(),
                WardCrystals.DEFENSE_CRYSTAL.get(), WardCrystals.CRYSTAL.get(), WardCrystals.SHARD.get(), WardCrystals.ORE_ITEM.get(),
                WardCrystals.DEEPSLATE_ORE_ITEM.get());
        for (Item item : wardItems) {
            String label = BuiltInRegistries.ITEM.getKey(item).toString();
            check(allItems.stream().filter(stack -> stack.is(item)).count() == 1,
                    label + " appears once in JEI's ingredient list");
            check(jei.getIngredientVisibility().isIngredientVisible(VanillaTypes.ITEM_STACK, new ItemStack(item)),
                    label + " is visible in JEI");
            var focus = focuses.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, new ItemStack(item));
            var info = manager.createRecipeLookup(RecipeTypes.INFORMATION).limitFocus(List.of(focus)).get().toList();
            check(!info.isEmpty(), label + " has a discoverable information page");
            check(info.stream().allMatch(page -> !page.getDescription().isEmpty()
                            && page.getDescription().stream().anyMatch(text -> !text.getString().isBlank())),
                    label + " information pages contain rendered text");
            check(info.stream().flatMap(page -> page.getDescription().stream())
                            .noneMatch(text -> text.getString().contains("jei.arcane_ward.")),
                    label + " information pages resolve their translations");
        }

        ItemStack nativeScroll = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.createScrollContainer(WardSpells.MANA_TRANSFER.get(), 1, nativeScroll);
        check(allItems.stream().anyMatch(stack -> ItemStack.isSameItemSameComponents(stack, nativeScroll)),
                "JEI lists the exact native Mana Transfer level-I scroll, including its spell components");
        check(jei.getIngredientVisibility().isIngredientVisible(VanillaTypes.ITEM_STACK, nativeScroll),
                "the configured Mana Transfer scroll is visible");

        CreativeModeTabs.tryRebuildTabContents(minecraft.level.enabledFeatures(),
                minecraft.player.canUseGameMasterBlocks(), minecraft.level.registryAccess());
        var arcanumTab = BuiltInRegistries.CREATIVE_MODE_TAB.get(
                ResourceLocation.fromNamespaceAndPath("arcanum", "arcanum"));
        check(arcanumTab != null, "the existing Arcanum creative tab is registered");
        Collection<ItemStack> arcanumItems = arcanumTab.getDisplayItems();
        for (Item item : wardItems) {
            check(arcanumItems.stream().filter(stack -> stack.is(item)).count() == 1,
                    BuiltInRegistries.ITEM.getKey(item) + " appears once in the real Arcanum creative tab");
        }
        check(arcanumItems.stream().filter(stack -> ItemStack.isSameItemSameComponents(stack, nativeScroll)).count() == 1,
                "Arcanum's tab contains exactly one native Mana Transfer level-I scroll");
        ResourceLocation grimoireId = ResourceLocation.fromNamespaceAndPath("arcanum", "grimoire");
        check(BuiltInRegistries.ITEM.containsKey(grimoireId), "Arcanum's original grimoire remains registered");
        check(arcanumItems.stream().anyMatch(stack -> stack.is(BuiltInRegistries.ITEM.get(grimoireId))),
                "Arcanum's original grimoire remains visible in its creative tab");

        var craftingCategory = manager.getRecipeCategory(RecipeTypes.CRAFTING);
        check(craftingCategory != null, "native crafting category is available");
        List<RecipeHolder<CraftingRecipe>> nativeRecipes = minecraft.level.getRecipeManager()
                .getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING);
        List<RecipeHolder<CraftingRecipe>> indexedRecipes = manager.createRecipeLookup(RecipeTypes.CRAFTING).get().toList();
        for (String name : List.of("arcane_crystal", "stone_totem", "defense_crystal", "totem", "mana_transfer_scroll")) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arcane_ward", name);
            var nativeMatches = nativeRecipes.stream().filter(holder -> holder.id().equals(id)).toList();
            check(nativeMatches.size() == 1, id + " is loaded exactly once by the client recipe manager");
            RecipeHolder<CraftingRecipe> recipe = nativeMatches.getFirst();
            check(indexedRecipes.stream().filter(holder -> holder.id().equals(id)).count() == 1,
                    id + " is indexed exactly once in JEI crafting");
            ItemStack output = recipe.value().getResultItem(minecraft.level.registryAccess());
            check(!output.isEmpty(), id + " has a valid configured output");
            if (name.equals("mana_transfer_scroll")) {
                check(ItemStack.isSameItemSameComponents(output, nativeScroll),
                        "crafting output and native scroll have identical components/subtypes");
            }
            var outputFocus = focuses.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, output);
            long outputMatches = manager.createRecipeLookup(RecipeTypes.CRAFTING).limitFocus(List.of(outputFocus))
                    .get().filter(holder -> holder.id().equals(id)).count();
            check(outputMatches == 1, "R/output lookup finds " + id + " once");

            Map<Item, Long> expectedInputs = recipe.value().getIngredients().stream()
                    .flatMap(ingredient -> java.util.Arrays.stream(ingredient.getItems()))
                    .collect(Collectors.groupingBy(ItemStack::getItem, LinkedHashMap::new, Collectors.counting()));
            if (name.equals("arcane_crystal")) {
                check(expectedInputs.equals(Map.of(WardCrystals.SHARD.get(), 9L)),
                        "whole Arcane Crystal crafting requires exactly nine crystal fragments");
                check(output.is(WardCrystals.CRYSTAL.get()) && output.getCount() == 1,
                        "nine fragments produce exactly one whole Arcane Crystal");
            }
            for (Item input : expectedInputs.keySet()) {
                var inputFocus = focuses.createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, new ItemStack(input));
                long inputMatches = manager.createRecipeLookup(RecipeTypes.CRAFTING).limitFocus(List.of(inputFocus))
                        .get().filter(holder -> holder.id().equals(id)).count();
                check(inputMatches == 1, "U/input lookup finds " + id + " from " + BuiltInRegistries.ITEM.getKey(input));
            }

            var drawable = manager.createRecipeLayoutDrawable(craftingCategory, recipe, focuses.getEmptyFocusGroup());
            check(drawable.isPresent(), "JEI constructs the real crafting layout for " + id);
            IRecipeLayoutDrawable<RecipeHolder<CraftingRecipe>> layout = drawable.orElseThrow();
            List<ItemStack> shownOutputs = layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.OUTPUT)
                    .stream().flatMap(IRecipeSlotView::getItemStacks).toList();
            check(shownOutputs.size() == 1 && ItemStack.isSameItemSameComponents(shownOutputs.getFirst(), output),
                    "JEI layout preserves the complete output for " + id);
            Map<Item, Long> shownInputs = layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.INPUT)
                    .stream().flatMap(IRecipeSlotView::getItemStacks)
                    .collect(Collectors.groupingBy(ItemStack::getItem, LinkedHashMap::new, Collectors.counting()));
            check(shownInputs.equals(expectedInputs), "JEI layout shows every ingredient/count for " + id);
        }
    }

    private void check(boolean passed, String message) {
        assertions++;
        if (!passed) throw new AssertionError(message);
        LOG.info("[ARCANE_WARD_JEI_SMOKE] OK {}", message);
    }
}
