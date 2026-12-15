package dev.arcanum.irons;

import dev.arcanum.irons.skilltree.LegacyTreeAttributes;
import dev.arcanum.irons.client.ArcanumClient;
import dev.arcanum.irons.command.ArcanumCommands;
import dev.arcanum.irons.grimoire.NativeBookEditorTrigger;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.manafamiliar.ManaFamiliarModule;
import dev.arcanum.irons.manabirth.ManaBirthController;
import dev.arcanum.irons.robes.MageRobesModule;
import dev.arcanum.irons.tuning.TuningBackend;
import dev.arcanum.irons.validation.StartupProbe;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

@Mod(ArcanumCore.MOD_ID)
public final class ArcanumCore {
    public static final String MOD_ID = "arcanum";

    public ArcanumCore(IEventBus modBus, ModContainer container) {
        LegacyTreeAttributes.register(modBus);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                dev.arcanum.irons.combatclash.CombatClashConfig.SPEC, "arcanum-combat-clash-server.toml");
        dev.arcanum.irons.combatclash.CombatClashModule.register(modBus);
        dev.arcanum.irons.combatclash.slam.GroundSlamModule.register(modBus, container);
        dev.arcanum.irons.armedguard.ArmedGuardModule.register(modBus);
        ArcanumItems.register(modBus);
        MageRobesModule.register(modBus);
        ManaBirthController.register(container);
        dev.arcanum.irons.nomanaskill.NoManaSkillProgressModule.register(modBus);
        ManaFamiliarModule.register(modBus);
        TuningBackend.register(modBus);
        NativeBookEditorTrigger.register();
        NeoForge.EVENT_BUS.addListener(ArcanumCommands::register);
        StartupProbe.register();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,
                    dev.arcanum.irons.client.armedguard.ArmedGuardClientConfig.SPEC,
                    "arcanum-armed-guard-client.toml");
            container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,
                    dev.arcanum.irons.client.combatclash.CombatClashClientConfig.SPEC, "arcanum-combat-clash-client.toml");
            ArcanumClient.register(modBus);
        }
    }
}
