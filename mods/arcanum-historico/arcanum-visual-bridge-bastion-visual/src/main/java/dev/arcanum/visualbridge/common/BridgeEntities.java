package dev.arcanum.visualbridge.common;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.common.entity.BastionPlateEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class BridgeEntities {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ArcanumVisualBridge.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<BastionPlateEntity>> BASTION_PLATE =
            TYPES.register("bastion_plate", () -> EntityType.Builder.<BastionPlateEntity>of(
                    BastionPlateEntity::new, MobCategory.MISC).sized(1.1F, 0.05F)
                    .clientTrackingRange(8).updateInterval(1).noSave().noSummon()
                    .build(ArcanumVisualBridge.MOD_ID + ":bastion_plate"));
    public static void register(IEventBus bus) { TYPES.register(bus); }
    private BridgeEntities() { }
}
