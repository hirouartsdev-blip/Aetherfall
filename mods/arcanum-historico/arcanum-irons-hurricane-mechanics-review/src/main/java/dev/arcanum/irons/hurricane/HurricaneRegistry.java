package dev.arcanum.irons.hurricane;

import dev.arcanum.irons.hurricane.field.HurricaneFieldConfig;
import dev.arcanum.irons.hurricane.field.HurricaneFieldEntity;
import dev.arcanum.irons.hurricane.field.HurricaneFieldRuntime;
import dev.arcanum.irons.hurricane.field.HurricanePhysics;
import dev.arcanum.irons.hurricane.network.HurricaneNetwork;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Two spell identities share one transient field, registered beside the existing pilot. */
public final class HurricaneRegistry {
    private static final DeferredRegister<AbstractSpell> SPELLS =
            DeferredRegister.create(SpellRegistry.SPELL_REGISTRY_KEY, "arcanum");
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, "arcanum");
    public static final DeferredHolder<AbstractSpell, HurricaneSpell> HURRICANE =
            SPELLS.register("hurricane", () -> new HurricaneSpell(false));
    public static final DeferredHolder<AbstractSpell, HurricaneSpell> FIRE_HURRICANE =
            SPELLS.register("fire_hurricane", () -> new HurricaneSpell(true));
    public static final DeferredHolder<EntityType<?>, EntityType<HurricaneFieldEntity>> FIELD =
            ENTITIES.register("hurricane_field", () -> EntityType.Builder.<HurricaneFieldEntity>of(
                    HurricaneFieldEntity::new, MobCategory.MISC).sized(6, 10)
                    .clientTrackingRange(8).updateInterval(1).noSave().noSummon()
                    .build("arcanum:hurricane_field"));

    public static void register(IEventBus modBus, ModContainer container) {
        SPELLS.register(modBus);
        ENTITIES.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, HurricaneFieldConfig.SPEC, "arcanum-hurricane-server.toml");
        container.registerConfig(ModConfig.Type.SERVER, HurricaneChargeConfig.SPEC, "arcanum-hurricane-charge-server.toml");
        modBus.addListener(HurricaneNetwork::register);
        NeoForge.EVENT_BUS.register(HurricaneCastController.class);
        HurricaneFieldRuntime.register();
        HurricanePhysics.register();
        NeoForge.EVENT_BUS.addListener(HurricaneCommands::register);
    }

    private HurricaneRegistry() { }
}
