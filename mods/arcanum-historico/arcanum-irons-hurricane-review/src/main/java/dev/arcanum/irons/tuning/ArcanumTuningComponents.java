package dev.arcanum.irons.tuning;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The integrator registers this on the mod event bus; this class has no independent mod bootstrap. */
public final class ArcanumTuningComponents {
    public static final String MOD_ID = "arcanum";
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BookSpellTuning>> SPELL_TUNING =
            COMPONENTS.register("spell_tuning", () -> DataComponentType.<BookSpellTuning>builder()
                    .persistent(BookSpellTuning.CODEC)
                    .networkSynchronized(BookSpellTuning.STREAM_CODEC)
                    .cacheEncoding()
                    .build());

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    private ArcanumTuningComponents() { }
}
