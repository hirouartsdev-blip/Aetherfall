package dev.arcanum.visualbridge.progression;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.EnumMap;
import java.util.Map;

/** Native attributes make existing PST attribute bonuses effective without a parallel talent store. */
public final class BridgeAttributes {
    public static final DeferredRegister<Attribute> REGISTRY = DeferredRegister.create(Registries.ATTRIBUTE, ArcanumVisualBridge.MOD_ID);
    public static final DeferredHolder<Attribute, Attribute> MANA_EFFICIENCY = discount("mana_efficiency");
    public static final DeferredHolder<Attribute, Attribute> MANA_ACCESS = REGISTRY.register("mana_access",
            () -> new RangedAttribute("attribute.arcanum_visual_bridge.mana_access", 1, 0, 1).setSyncable(true));
    public static final DeferredHolder<Attribute, Attribute> WIND_POWER = multiplier("wind_power");
    public static final DeferredHolder<Attribute, Attribute> WIND_DURATION = multiplier("wind_duration");
    public static final Map<Element, DeferredHolder<Attribute, Attribute>> ELEMENT_EFFICIENCY = new EnumMap<>(Element.class);
    static { for (Element element : Element.values()) ELEMENT_EFFICIENCY.put(element, discount(element.name().toLowerCase(java.util.Locale.ROOT) + "_efficiency")); }
    private static DeferredHolder<Attribute, Attribute> discount(String id) {
        return REGISTRY.register(id, () -> new RangedAttribute("attribute.arcanum_visual_bridge." + id, 0, 0, 0.5).setSyncable(true));
    }
    private static DeferredHolder<Attribute, Attribute> multiplier(String id) {
        return REGISTRY.register(id, () -> new RangedAttribute("attribute.arcanum_visual_bridge." + id, 1, 1, 3).setSyncable(true));
    }
    public static void register(IEventBus bus) {
        REGISTRY.register(bus);
        bus.addListener((EntityAttributeModificationEvent event) -> {
            for (var attribute : REGISTRY.getEntries()) event.add(EntityType.PLAYER, attribute);
        });
    }
    public static double value(LivingEntity player, DeferredHolder<Attribute, Attribute> attribute, double fallback) {
        var instance = player == null ? null : player.getAttribute(attribute);
        return instance == null ? fallback : instance.getValue();
    }
    private BridgeAttributes() {}
}
