package dev.arcanum.irons.grimoire;

import io.redspace.ironsspellbooks.api.item.ISpellbook;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Shift-right-click entry point for editing native Iron's spellbooks. */
public final class NativeBookEditorTrigger {
    private static final ResourceLocation ARCANUM_GRIMOIRE =
            ResourceLocation.fromNamespaceAndPath("arcanum", "grimoire");
    private static boolean registered;

    /** Installed by the client UI; intentionally safe to leave unset on a dedicated server. */
    public static volatile Runnable OPEN_EDITOR = () -> { };

    public static void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(NativeBookEditorTrigger::onRightClickItem);
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (!player.isShiftKeyDown()) return;

        ItemStack usedStack = event.getItemStack();
        if (!isSpellbook(usedStack) || isArcanumGrimoire(usedStack)) return;

        // Vanilla may try the off hand after the main hand. Preserve the main-hand
        // book as the selected target and consume the off-hand attempt without a
        // second editor-open request.
        if (event.getHand() == InteractionHand.OFF_HAND && isSpellbook(player.getMainHandItem())) {
            consume(event);
            return;
        }

        consume(event);
        if (event.getSide() == LogicalSide.CLIENT) OPEN_EDITOR.run();
    }

    private static boolean isSpellbook(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ISpellbook;
    }

    private static boolean isArcanumGrimoire(ItemStack stack) {
        return !stack.isEmpty() && ARCANUM_GRIMOIRE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static void consume(PlayerInteractEvent.RightClickItem event) {
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    private NativeBookEditorTrigger() { }
}
