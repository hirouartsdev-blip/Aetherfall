package dev.arcanum.irons.spells;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Transient server-authored spell projectiles; no saved entity or copied Iron's assets. */
public final class ArcanumEntities {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, "arcanum");
    public static final DeferredHolder<EntityType<?>, EntityType<ArcanumFireballEntity>> FIREBALL =
            ENTITIES.register("fireball_projectile", () -> EntityType.Builder.<ArcanumFireballEntity>of(
                    ArcanumFireballEntity::new, MobCategory.MISC).sized(1, 1)
                    .clientTrackingRange(8).updateInterval(1).noSave().noSummon()
                    .build("arcanum:fireball_projectile"));

    public static void register(IEventBus bus) { ENTITIES.register(bus); }
    private ArcanumEntities() { }
}
