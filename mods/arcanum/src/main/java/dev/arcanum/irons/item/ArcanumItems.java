package dev.arcanum.irons.item;

import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import net.minecraft.core.registries.Registries;
import dev.arcanum.irons.robes.item.MageRobesItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ArcanumItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("arcanum");
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "arcanum");
    public static final DeferredItem<ArcanumGrimoireItem> GRIMOIRE = ITEMS.register("grimoire",
            () -> new ArcanumGrimoireItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        TABS.register("arcanum", () -> CreativeModeTab.builder()
                .title(Component.literal("Arcanum"))
                .icon(() -> new ItemStack(GRIMOIRE.get()))
                .withTabsBefore(CreativeModeTabs.COMBAT)
                .displayItems((parameters, output) -> {
                    output.accept(pilotGrimoire());
                    MageRobesItems.all().forEach(holder -> output.accept(holder.get()));
                    dev.arcanum.irons.staffs.StaffsItems.all().forEach(holder -> output.accept(holder.get()));
                })
                .build());
        TABS.register(bus);
    }

    /** Container contents may be displayed on the client; the unique tuning identity is server-assigned. */
    public static ItemStack pilotGrimoire() {
        ItemStack book = new ItemStack(GRIMOIRE.get());
        var spells = ISpellContainer.create(8, true, true).mutableCopy();
        if (!spells.addSpellAtIndex(SpellRegistry.FIREBALL_SPELL.get(), 1, 0, true))
            throw new IllegalStateException("Could not populate Arcanum grimoire");
        ISpellContainer.set(book, spells.toImmutable());
        return book;
    }
    private ArcanumItems() { }
}
