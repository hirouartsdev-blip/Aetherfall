package dev.arcanum.visualbridge.common;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.progression.DebugController;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class BridgeItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ArcanumVisualBridge.MOD_ID);
    public static final DeferredItem<Item> DEBUG_COMPASS = ITEMS.register("debug_compass", () -> new Item(new Item.Properties().stacksTo(1)) {
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer serverPlayer) DebugController.open(serverPlayer);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    });
    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(DEBUG_COMPASS.get());
        });
    }
    private BridgeItems() {}
}
