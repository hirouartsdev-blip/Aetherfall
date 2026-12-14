package dev.minezinho.ward;

import dev.minezinho.ward.crystal.WardCrystals;
import dev.minezinho.ward.spell.WardSpells;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

import java.util.List;

/** Adds the ward's crafting chain to Arcanum without linking to optional Arcanum classes. */
public final class WardCreativeTab {
    private static final ResourceKey<CreativeModeTab> ARCANUM = ResourceKey.create(
            Registries.CREATIVE_MODE_TAB, ResourceLocation.fromNamespaceAndPath("arcanum", "arcanum"));

    public static void register(IEventBus bus) {
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey().equals(ARCANUM)) stacks().forEach(event::accept);
        });
    }

    /** Fresh stacks keep creative inventory and JEI aligned, including the native spell component. */
    public static List<ItemStack> stacks() {
        ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.createScrollContainer(WardSpells.MANA_TRANSFER.get(), 1, scroll);
        return List.of(WardBlocks.TOTEM_ITEM.toStack(), WardCrystals.STONE_TOTEM.toStack(),
                WardCrystals.DEFENSE_CRYSTAL.toStack(), WardCrystals.SHARD.toStack(), WardCrystals.CRYSTAL.toStack(),
                WardCrystals.ORE_ITEM.toStack(), WardCrystals.DEEPSLATE_ORE_ITEM.toStack(),
                WardCrystals.SMALL_CLUSTER_ITEM.toStack(), WardCrystals.MEDIUM_CLUSTER_ITEM.toStack(),
                WardCrystals.LARGE_CLUSTER_ITEM.toStack(), scroll);
    }

    private WardCreativeTab() {}
}
