package io.redspace.ironsspellbooks.registries;

import com.mojang.serialization.MapCodec;
import io.redspace.ironsspellbooks.loot.AppendLootModifier;
import io.redspace.ironsspellbooks.loot.FurledMapLootFunction;
import io.redspace.ironsspellbooks.loot.RandomizeRingEnhancementFunction;
import io.redspace.ironsspellbooks.loot.RandomizeSpellFunction;
import io.redspace.ironsspellbooks.loot.ReplaceLootModifier;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries.Keys;

public class LootRegistry {
   public static final DeferredRegister<LootItemFunctionType<?>> LOOT_FUNCTIONS = DeferredRegister.create(Registries.LOOT_FUNCTION_TYPE, "irons_spellbooks");
   public static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT_MODIFIER_SERIALIZERS = DeferredRegister.create(
      Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, "irons_spellbooks"
   );
   public static final Supplier<LootItemFunctionType<?>> RANDOMIZE_SPELL_FUNCTION = LOOT_FUNCTIONS.register(
      "randomize_spell", () -> new LootItemFunctionType(RandomizeSpellFunction.CODEC)
   );
   public static final Supplier<LootItemFunctionType<?>> RANDOMIZE_SPELL_RING_FUNCTION = LOOT_FUNCTIONS.register(
      "randomize_ring_enhancement", () -> new LootItemFunctionType(RandomizeRingEnhancementFunction.CODEC)
   );
   public static final Supplier<LootItemFunctionType<?>> SET_FURLED_MAP_FUNCTION = LOOT_FUNCTIONS.register(
      "set_furled_map", () -> new LootItemFunctionType(FurledMapLootFunction.CODEC)
   );
   public static final Supplier<MapCodec<? extends IGlobalLootModifier>> APPEND_LOOT_MODIFIER = LOOT_MODIFIER_SERIALIZERS.register(
      "append_loot", AppendLootModifier.CODEC
   );
   public static final Supplier<MapCodec<? extends IGlobalLootModifier>> REPLACE_LOOT_MODIFIER = LOOT_MODIFIER_SERIALIZERS.register(
      "replace_loot", ReplaceLootModifier.CODEC
   );

   public static void register(IEventBus eventBus) {
      LOOT_FUNCTIONS.register(eventBus);
      LOOT_MODIFIER_SERIALIZERS.register(eventBus);
   }
}
