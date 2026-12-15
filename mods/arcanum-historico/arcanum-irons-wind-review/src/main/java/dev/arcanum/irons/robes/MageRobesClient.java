package dev.arcanum.irons.robes;

import dev.arcanum.irons.robes.item.MageRobesItems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Internal client-side listeners. MageRobesModule is the only module registration API. */
final class MageRobesClient {
    static void register(IEventBus modBus) {
        modBus.addListener(MageRobesClient::registerItemColors);
    }

    private static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        for (var holder : MageRobesItems.all()) {
            event.register((stack, tintIndex) -> switch (tintIndex) {
                case 0 -> stack.getOrDefault(MageRobesComponents.MAIN_TINT.get(), 0xFFFFFF);
                case 1 -> stack.getOrDefault(MageRobesComponents.DETAIL_TINT.get(), 0xFFFFFF);
                default -> -1;
            }, holder.get());
        }
    }

    private MageRobesClient() { }
}
