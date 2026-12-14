package dev.arcanum.irons.tuning;

import io.redspace.ironsspellbooks.compat.Curios;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;

/** Explicit server-side hand/Curios swap. The displaced book goes back to the same hand. */
final class TuningBookEquipment {
    static boolean equip(ServerPlayer player, ItemStack book) {
        InteractionHand hand = player.getMainHandItem() == book ? InteractionHand.MAIN_HAND
                : player.getOffhandItem() == book ? InteractionHand.OFF_HAND : null;
        if (hand == null || book.getCount() != 1) return false;
        var inventory = CuriosApi.getCuriosInventory(player).orElse(null);
        if (inventory == null || !inventory.isSlotActive(Curios.SPELLBOOK_SLOT, 0)) return false;
        var handler = inventory.getStacksHandler(Curios.SPELLBOOK_SLOT).orElse(null);
        if (handler == null || handler.getStacks().getSlots() < 1) return false;
        var stacks = handler.getStacks();
        ItemStack previous = stacks.getStackInSlot(0);
        var context = new SlotContext(Curios.SPELLBOOK_SLOT, player, 0, false, true);
        var curio = CuriosApi.getCurio(book).orElse(null);
        if (!CuriosApi.isStackValid(context, book) || !stacks.isItemValid(0, book)
                || curio == null || !curio.canEquip(context) || !curio.canEquipFromUse(context)) return false;
        if (!previous.isEmpty() && !CuriosApi.getCurio(previous).map(c -> c.canUnequip(context)).orElse(false)) return false;
        // Recheck exact stack identities after capability hooks before changing either slot.
        if (player.getItemInHand(hand) != book || stacks.getStackInSlot(0) != previous) return false;
        player.setItemInHand(hand, previous);
        stacks.setStackInSlot(0, book);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        return true;
    }
    private TuningBookEquipment() { }
}
