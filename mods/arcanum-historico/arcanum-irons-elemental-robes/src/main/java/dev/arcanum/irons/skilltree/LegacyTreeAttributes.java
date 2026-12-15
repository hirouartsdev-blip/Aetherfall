package dev.arcanum.irons.skilltree;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registry compatibility for the existing Arcanum PST data, without loading Ars. */
public final class LegacyTreeAttributes {
    private static final String NAMESPACE = "arcanum_visual_bridge";
    private static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(Registries.ATTRIBUTE, NAMESPACE);

    static {
        // Names, defaults and bounds are copied from the original BridgeAttributes.
        add("mana_access", 1, 0, 1);
        add("mana_efficiency", 0, 0, 0.5);
        add("wind_power", 1, 1, 3);
        add("wind_duration", 1, 1, 3);
        for (String element : new String[] {"arcane", "earth", "fire", "gravity", "holy",
                "ice", "lightning", "nature", "necromancy", "summoning", "time", "void",
                "water", "wind"}) {
            add(element + "_efficiency", 0, 0, 0.5);
        }
    }

    private static void add(String name, double initial, double minimum, double maximum) {
        ATTRIBUTES.register(name, () -> new RangedAttribute(
                "attribute." + NAMESPACE + "." + name, initial, minimum, maximum).setSyncable(true));
    }

    /** Call once from the Iron core constructor with its mod event bus. */
    public static void register(IEventBus modBus) {
        // An existing legacy bridge remains the owner when that mod is present.
        if (ModList.get().isLoaded(NAMESPACE)) return;
        ATTRIBUTES.register(modBus);
        modBus.addListener((EntityAttributeModificationEvent event) -> {
            for (var attribute : ATTRIBUTES.getEntries()) event.add(EntityType.PLAYER, attribute);
        });
    }

    private LegacyTreeAttributes() {}
}
