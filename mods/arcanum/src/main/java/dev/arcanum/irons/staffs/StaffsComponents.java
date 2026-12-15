package dev.arcanum.irons.staffs;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Transient (not saved) stack data: the casting window only matters while it is being seen. */
public final class StaffsComponents {
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, StaffsModule.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<StaffGlow>> GLOW =
            COMPONENTS.register("staff_glow", () -> DataComponentType.<StaffGlow>builder()
                    .networkSynchronized(StaffGlow.STREAM_CODEC)
                    .build());

    static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    private StaffsComponents() { }
}
