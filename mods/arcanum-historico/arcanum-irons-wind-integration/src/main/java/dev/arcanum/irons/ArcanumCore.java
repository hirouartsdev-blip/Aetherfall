package dev.arcanum.irons;

import dev.arcanum.irons.skilltree.LegacyTreeAttributes;
import dev.arcanum.irons.client.ArcanumClient;
import dev.arcanum.irons.command.ArcanumCommands;
import dev.arcanum.irons.grimoire.NativeBookEditorTrigger;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.manafamiliar.ManaFamiliarModule;
import dev.arcanum.irons.hurricane.HurricaneRegistry;
import dev.arcanum.irons.spells.ArcanumEntities;
import dev.arcanum.irons.spells.ArcanumSpellRegistry;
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
        ArcanumItems.register(modBus);
        ArcanumEntities.register(modBus);
        ArcanumSpellRegistry.register(modBus);
        MageRobesModule.register(modBus);
        ManaFamiliarModule.register(modBus);
        HurricaneRegistry.register(modBus, container);
        TuningBackend.register(modBus);
        NativeBookEditorTrigger.register();
        NeoForge.EVENT_BUS.addListener(ArcanumCommands::register);
        StartupProbe.register();
        if (FMLEnvironment.dist == Dist.CLIENT) ArcanumClient.register(modBus);
    }
}
