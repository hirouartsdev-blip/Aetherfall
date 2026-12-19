package dev.arcanum.irons.armedguard;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ArmedGuardAttributes {
    private static final DeferredRegister<Attribute> REGISTRY = DeferredRegister.create(Registries.ATTRIBUTE, "arcanum");
    public static final DeferredHolder<Attribute, Attribute> ACCESS = add("armed_guard_access", 0, 0, 1);
    public static final DeferredHolder<Attribute, Attribute> CAPACITY = add("armed_guard_capacity", 100, 20, 1000);
    public static final DeferredHolder<Attribute, Attribute> RECOVERY = add("armed_guard_recovery", 1, .2, 5);

    private static DeferredHolder<Attribute, Attribute> add(String name, double value, double min, double max) {
        return REGISTRY.register(name, () -> new RangedAttribute("attribute.arcanum." + name, value, min, max).setSyncable(true));
    }
    public static void register(IEventBus bus) {
        REGISTRY.register(bus);
        bus.addListener((EntityAttributeModificationEvent event) -> {
            for (var attribute : REGISTRY.getEntries()) event.add(EntityType.PLAYER, attribute);
        });
    }
    private ArmedGuardAttributes() {}
}
