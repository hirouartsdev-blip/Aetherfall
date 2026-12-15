package dev.arcanum.irons.robes;

import dev.arcanum.irons.robes.item.MageRobesItems;
import dev.arcanum.irons.robes.client.ConceptRobeMaterials;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Internal client-side listeners. MageRobesModule is the only module registration API. */
final class MageRobesClient {
    static void register(IEventBus modBus) {
        modBus.addListener(MageRobesClient::registerItemColors);
        modBus.addListener(MageRobesClient::setupItemProperties);
    }

    private static void setupItemProperties(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            var property = ResourceLocation.fromNamespaceAndPath("arcanum", "accessory_dyed");
            for (var holder : MageRobesItems.all()) {
                ItemProperties.register(holder.get(), property, (stack, level, entity, seed) ->
                        stack.getOrDefault(MageRobesComponents.ACCESSORY_TINT.get(), -1) == -1 ? 0 : 1);
                var school = holder.get().school();
                if (ConceptRobeMaterials.usesConcept(school)) {
                    ItemProperties.register(holder.get(), ResourceLocation.fromNamespaceAndPath("arcanum", "main_dyed"),
                            (stack, level, entity, seed) -> ConceptRobeMaterials.isDyed(school, stack, "cloth") ? 1 : 0);
                    ItemProperties.register(holder.get(), ResourceLocation.fromNamespaceAndPath("arcanum", "detail_dyed"),
                            (stack, level, entity, seed) -> ConceptRobeMaterials.isDyed(school, stack, "trim") ? 1 : 0);
                }
            }
        });
    }

    private static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        for (var holder : MageRobesItems.all()) {
            var school = holder.get().school();
            event.register((stack, tintIndex) -> switch (tintIndex) {
                case 0 -> ConceptRobeMaterials.usesConcept(school) ? ConceptRobeMaterials.tint(school, stack, "cloth")
                        : stack.getOrDefault(MageRobesComponents.MAIN_TINT.get(), 0xFFFFFF);
                case 1 -> ConceptRobeMaterials.usesConcept(school) ? ConceptRobeMaterials.tint(school, stack, "trim")
                        : stack.getOrDefault(MageRobesComponents.DETAIL_TINT.get(), 0xFFFFFF);
                case 3 -> ConceptRobeMaterials.usesConcept(school) ? ConceptRobeMaterials.tint(school, stack, "accessory")
                        : stack.getOrDefault(MageRobesComponents.ACCESSORY_TINT.get(), -1);
                default -> -1;
            }, holder.get());
        }
    }

    private MageRobesClient() { }
}
