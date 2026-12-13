package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class LweEntities {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, LivingWorld.MOD_ID);

    /**
     * Corpo genérico de teste da Fase 2. As espécies próprias (Goblin, Ogro…) ganham entidades
     * e modelos próprios a partir da Fase 3.
     */
    public static final DeferredHolder<EntityType<?>, EntityType<PersonaBody>> PERSONA_BODY = ENTITIES.register("persona_body",
            () -> EntityType.Builder.of(PersonaBody::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .clientTrackingRange(10)
                    .build(LivingWorld.MOD_ID + ":persona_body"));

    /** Goblin: pequeno, ágil, engenheiro e comerciante. */
    public static final DeferredHolder<EntityType<?>, EntityType<CivilianBody>> GOBLIN = ENTITIES.register("goblin",
            () -> EntityType.Builder.of(CivilianBody::new, MobCategory.MISC)
                    .sized(0.6f, 1.25f)
                    .eyeHeight(1.05f)
                    .clientTrackingRange(10)
                    .build(LivingWorld.MOD_ID + ":goblin"));

    /** Ogro: grande e forte; carrega, constrói e luta. */
    public static final DeferredHolder<EntityType<?>, EntityType<CivilianBody>> OGRE = ENTITIES.register("ogre",
            () -> EntityType.Builder.of(CivilianBody::new, MobCategory.MISC)
                    .sized(1.3f, 2.7f)
                    .eyeHeight(2.35f)
                    .clientTrackingRange(10)
                    .build(LivingWorld.MOD_ID + ":ogre"));

    /** Villager: mesmo tamanho do Villager do Minecraft. Comércio, lavoura e, nas naves, tripulação da Liga. */
    public static final DeferredHolder<EntityType<?>, EntityType<CivilianBody>> VILLAGER = ENTITIES.register("villager",
            () -> EntityType.Builder.of(CivilianBody::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .eyeHeight(1.62f)
                    .clientTrackingRange(10)
                    .build(LivingWorld.MOD_ID + ":villager"));

    /** Pillager: soldado da Legião; nas naves, tripulação da Legião. */
    public static final DeferredHolder<EntityType<?>, EntityType<CivilianBody>> PILLAGER = ENTITIES.register("pillager",
            () -> EntityType.Builder.of(CivilianBody::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .eyeHeight(1.62f)
                    .clientTrackingRange(10)
                    .build(LivingWorld.MOD_ID + ":pillager"));

    /** Guarda Villager: mesmo tamanho do Villager, com a armadura desenhada no modelo (cor pelo material). */
    public static final DeferredHolder<EntityType<?>, EntityType<CivilianBody>> VILLAGER_GUARD = ENTITIES.register("villager_guard",
            () -> EntityType.Builder.of(CivilianBody::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .eyeHeight(1.62f)
                    .clientTrackingRange(10)
                    .build(LivingWorld.MOD_ID + ":villager_guard"));

    /**
     * Campeão Villager (Fase 5): um Villager treinado para a guerra, maior e musculoso, feito para enfrentar os
     * Pillagers de frente. Corpo da profissão {@code livingworld:champion}.
     */
    public static final DeferredHolder<EntityType<?>, EntityType<CivilianBody>> VILLAGER_CHAMPION = ENTITIES.register("villager_champion",
            () -> EntityType.Builder.of(CivilianBody::new, MobCategory.MISC)
                    .sized(0.85f, 2.35f)
                    .eyeHeight(1.95f)
                    .clientTrackingRange(10)
                    .build(LivingWorld.MOD_ID + ":villager_champion"));

    /** Boia da linha de pesca do pescador NPC. */
    public static final DeferredHolder<EntityType<?>, EntityType<NpcBobber>> NPC_BOBBER = ENTITIES.register("npc_bobber",
            () -> EntityType.Builder.<NpcBobber>of(NpcBobber::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(4)
                    .updateInterval(5)
                    .noSave()
                    .build(LivingWorld.MOD_ID + ":npc_bobber"));

    /** Bala de canhão. */
    public static final DeferredHolder<EntityType<?>, EntityType<Cannonball>> CANNONBALL = ENTITIES.register("cannonball",
            () -> EntityType.Builder.<Cannonball>of(Cannonball::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build(LivingWorld.MOD_ID + ":cannonball"));

    private LweEntities() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener(LweEntities::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(PERSONA_BODY.get(), PersonaBody.createAttributes().build());
        event.put(GOBLIN.get(), CivilianBody.goblinAttributes().build());
        event.put(OGRE.get(), CivilianBody.ogreAttributes().build());
        event.put(VILLAGER.get(), CivilianBody.villagerAttributes().build());
        event.put(PILLAGER.get(), CivilianBody.pillagerAttributes().build());
        event.put(VILLAGER_CHAMPION.get(), CivilianBody.championAttributes().build());
        event.put(VILLAGER_GUARD.get(), CivilianBody.villagerAttributes().build());
    }
}
