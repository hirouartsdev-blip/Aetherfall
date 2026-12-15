package dev.aetherfall.golems;

import com.mojang.logging.LogUtils;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.physics.SablePhysics;
import dev.aetherfall.golems.spell.AwakenGolemSpell;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

import java.util.function.Supplier;

@Mod(AetherGolems.MODID)
public class AetherGolems {
    public static final String MODID = "aethergolems";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final DeferredRegister<AbstractSpell> SPELLS =
            DeferredRegister.create(SpellRegistry.SPELL_REGISTRY_KEY, MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);

    /** Semente Ancestral: o que a magia do Golem da Natureza faz brotar. */
    public static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> ANCIENT_SEED =
            ITEMS.registerSimpleItem("ancient_seed", new net.minecraft.world.item.Item.Properties()
                    .rarity(net.minecraft.world.item.Rarity.UNCOMMON));

    public static final Supplier<AbstractSpell> AWAKEN_GOLEM =
            SPELLS.register("awaken_golem", AwakenGolemSpell::new);
    public static final Supplier<AbstractSpell> AWAKEN_NATURE_GOLEM = SPELLS.register("awaken_nature_golem",
            () -> new AwakenGolemSpell("awaken_nature_golem", dev.aetherfall.golems.golem.GolemKind.NATURE,
                    io.redspace.ironsspellbooks.api.registry.SchoolRegistry.NATURE_RESOURCE));
    public static final Supplier<AbstractSpell> COMMAND_ATTACK = SPELLS.register("command_attack", dev.aetherfall.golems.spell.command.CommandAttackSpell::new);
    public static final Supplier<AbstractSpell> COMMAND_WALK = SPELLS.register("command_walk", dev.aetherfall.golems.spell.command.CommandWalkSpell::new);
    public static final Supplier<AbstractSpell> COMMAND_SLEEP = SPELLS.register("command_sleep", dev.aetherfall.golems.spell.command.CommandSleepSpell::new);
    public static final Supplier<AbstractSpell> COMMAND_HAND = SPELLS.register("command_hand", dev.aetherfall.golems.spell.command.CommandHandSpell::new);
    /** Zoltraak: feixe que apaga a matéria do golem e trava a regeneração (magia normal, vem em pergaminho/livro). */
    public static final Supplier<AbstractSpell> ZOLTRAAK = SPELLS.register("zoltraak", dev.aetherfall.golems.spell.ZoltraakSpell::new);
    /** Levitação: telecinese de qualquer coisa com física (corpos de blocos, bichos, itens); segurar, girar e arremessar. */
    public static final Supplier<AbstractSpell> LEVITATE = SPELLS.register("levitate", dev.aetherfall.golems.spell.LevitateSpell::new);

    public static final DeferredHolder<EntityType<?>, EntityType<GolemCoreEntity>> GOLEM_CORE =
            ENTITIES.register("golem_core", () -> EntityType.Builder
                    .<GolemCoreEntity>of(GolemCoreEntity::new, MobCategory.MISC)
                    .sized(0.8f, 0.8f)
                    .clientTrackingRange(16)
                    .fireImmune()
                    .build("golem_core"));

    public AetherGolems(IEventBus modBus, ModContainer container) {
        SPELLS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.INGREDIENTS) e.accept(ANCIENT_SEED.get());
        });
        ENTITIES.register(modBus);
        modBus.addListener(AetherGolems::onAttributes);
        modBus.addListener(dev.aetherfall.golems.net.CameraShake::register);
        modBus.addListener(dev.aetherfall.golems.net.ZoltraakBeam::register);
        modBus.addListener(dev.aetherfall.golems.net.MagicCircles::register);
        modBus.addListener(dev.aetherfall.golems.net.LevitateAura::register);
        container.registerConfig(ModConfig.Type.SERVER, GolemConfig.SPEC);

        NeoForge.EVENT_BUS.register(SablePhysics.class);
        NeoForge.EVENT_BUS.addListener(dev.aetherfall.golems.net.MagicCircles::onSpellCast);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) dev.aetherfall.golems.spell.LevitateSpell.tickThrown(sl);
        });
        NeoForge.EVENT_BUS.register(dev.aetherfall.golems.golem.GolemSeats.class);
        NeoForge.EVENT_BUS.addListener(dev.aetherfall.golems.golem.BlockDamage::onLevelTick);
        NeoForge.EVENT_BUS.addListener(dev.aetherfall.golems.golem.GroundShatter::onLevelTick);
        NeoForge.EVENT_BUS.addListener(dev.aetherfall.golems.golem.GroundShatter::onJoin);
        NeoForge.EVENT_BUS.register(dev.aetherfall.golems.spell.command.CommandInjector.class);

        // Roteiro de teste automático (só existe no ambiente de desenvolvimento; não vai no jar).
        if (Boolean.getBoolean("aethergolems.autotest")) {
            try {
                Class.forName("dev.aetherfall.golems.dev." + switch (String.valueOf(System.getenv("AG_SCENARIO"))) { case "features" -> "FeatureTest"; case "arena" -> "ArenaTest"; default -> "AutoTest"; } + "").getMethod("init").invoke(null);
            } catch (ReflectiveOperationException e) {
                LOGGER.error("AutoTest indisponível", e);
            }
        }
    }

    private static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(GOLEM_CORE.get(), GolemCoreEntity.createAttributes().build());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
