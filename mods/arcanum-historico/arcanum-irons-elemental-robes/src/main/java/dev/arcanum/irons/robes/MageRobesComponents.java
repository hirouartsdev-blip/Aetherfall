package dev.arcanum.irons.robes;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Persistent, stack-synchronized colors. They belong to the garment, not to a player or renderer cache. */
public final class MageRobesComponents {
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, MageRobesModule.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MAIN_TINT =
            COMPONENTS.register("mage_robe_main_tint", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.INT)
                    .cacheEncoding()
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> DETAIL_TINT =
            COMPONENTS.register("mage_robe_detail_tint", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.INT)
                    .cacheEncoding()
                    .build());

    /** -1 keeps each accessory material's original colors; every RGB value, including white, is an explicit dye. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ACCESSORY_TINT =
            COMPONENTS.register("mage_robe_accessory_tint", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.INT)
                    .cacheEncoding()
                    .build());

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    private MageRobesComponents() { }
}
