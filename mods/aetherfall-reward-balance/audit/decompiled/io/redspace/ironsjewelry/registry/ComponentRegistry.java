package io.redspace.ironsjewelry.registry;

import io.redspace.ironsjewelry.core.data.JewelryData;
import io.redspace.ironsjewelry.core.data.PatternDefinition;
import io.redspace.ironsjewelry.registry.IronsJewelryRegistries.Codecs;
import io.redspace.ironsjewelry.registry.IronsJewelryRegistries.Keys;
import java.util.function.UnaryOperator;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponentType.Builder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ComponentRegistry {
   private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, "irons_jewelry");
   public static final DeferredHolder<DataComponentType<?>, DataComponentType<JewelryData>> JEWELRY_COMPONENT = register(
      "jewelry_data", builder -> builder.persistent(JewelryData.CODEC).networkSynchronized(JewelryData.STREAM_CODEC).cacheEncoding()
   );
   public static final DeferredHolder<DataComponentType<?>, DataComponentType<Holder<PatternDefinition>>> STORED_PATTERN = register(
      "stored_pattern",
      builder -> builder.persistent(Codecs.PATTERN_REGISTRY_CODEC).networkSynchronized(ByteBufCodecs.holderRegistry(Keys.PATTERN_REGISTRY_KEY)).cacheEncoding()
   );

   public static void register(IEventBus eventBus) {
      COMPONENTS.register(eventBus);
   }

   private static <T> DeferredHolder<DataComponentType<?>, DataComponentType<T>> register(String pName, UnaryOperator<Builder<T>> pBuilder) {
      return COMPONENTS.register(pName, () -> pBuilder.apply(DataComponentType.builder()).build());
   }
}
