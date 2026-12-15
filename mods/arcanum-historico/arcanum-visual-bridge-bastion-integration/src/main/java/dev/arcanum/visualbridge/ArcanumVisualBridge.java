package dev.arcanum.visualbridge;

import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.ClientBootstrap;
import dev.arcanum.visualbridge.network.BridgeNetwork;
import dev.arcanum.visualbridge.server.ProjectileImpactBridge;
import dev.arcanum.visualbridge.server.CastGestureBridge;
import dev.arcanum.visualbridge.server.WindChannelController;
import dev.arcanum.visualbridge.physics.SableWindAdapter;
import dev.arcanum.visualbridge.physics.SableVortexAdapter;
import dev.arcanum.visualbridge.server.TornadoController;
import dev.arcanum.visualbridge.common.spell.BridgeSpells;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(ArcanumVisualBridge.MOD_ID)
public final class ArcanumVisualBridge {
    public static final String MOD_ID = "arcanum_visual_bridge";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ArcanumVisualBridge(IEventBus modBus, ModContainer container) {
        dev.arcanum.visualbridge.progression.BridgeAttributes.register(modBus);
        dev.arcanum.visualbridge.common.BridgeItems.register(modBus);
        dev.arcanum.visualbridge.common.BridgeEntities.register(modBus);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.progression.DebugController.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.progression.GlyphProgression.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.progression.ManaIntegration.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.progression.ManaProfileController.class);
        container.registerConfig(ModConfig.Type.SERVER, dev.arcanum.visualbridge.progression.ManaConfig.SPEC, "arcanum-mana-server.toml");
        BridgeSpells.registerGlyphs();
        dev.arcanum.visualbridge.common.BridgeParticles.register(modBus);
        modBus.addListener(BridgeNetwork::register);
        modBus.addListener(dev.arcanum.visualbridge.network.GeomancyNetwork::register);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.server.GeomancyController.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.server.BastionController.class);
        container.registerConfig(ModConfig.Type.SERVER, dev.arcanum.visualbridge.server.BastionConfig.SPEC, "arcanum-bastion-server.toml");
        container.registerConfig(ModConfig.Type.SERVER, dev.arcanum.visualbridge.server.GeomancyConfig.SPEC, "arcanum-geomancy-server.toml");
        NeoForge.EVENT_BUS.register(ProjectileImpactBridge.class);
        NeoForge.EVENT_BUS.register(CastGestureBridge.class);
        NeoForge.EVENT_BUS.register(WindChannelController.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.sustained.SustainedController.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.server.SpellInspection.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.server.HurricaneCastValidation.class);
        NeoForge.EVENT_BUS.register(dev.arcanum.visualbridge.server.HurricaneLaunchBridge.class);
        TornadoController.register();
        dev.arcanum.visualbridge.server.CrushController.register();
        container.registerConfig(ModConfig.Type.SERVER, WindChannelController.SPEC, "arcanum-physics-server.toml");
        container.registerConfig(ModConfig.Type.SERVER, dev.arcanum.visualbridge.sustained.SustainedController.SPEC, "arcanum-sustained-server.toml");
        container.registerConfig(ModConfig.Type.SERVER, dev.arcanum.visualbridge.server.HurricaneConfig.SPEC, "arcanum-hurricane-server.toml");
        container.registerConfig(ModConfig.Type.SERVER, dev.arcanum.visualbridge.server.CrushConfig.SPEC, "arcanum-crush-server.toml");
        if (ModList.get().isLoaded("sable")) {
            SableWindAdapter.register();
            SableVortexAdapter.register();
        }
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientBootstrap.register(modBus, container);
        }
        LOGGER.info("Arcanum: visual adapters and general wind channel loaded, with optional Sable physics");
    }
}
