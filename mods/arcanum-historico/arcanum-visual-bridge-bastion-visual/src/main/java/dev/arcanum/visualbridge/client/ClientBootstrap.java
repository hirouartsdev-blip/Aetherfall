package dev.arcanum.visualbridge.client;

import com.hollingsworth.arsnouveau.client.renderer.entity.StyledSpellRender;
import com.hollingsworth.arsnouveau.client.renderer.entity.RenderSpell;
import com.hollingsworth.arsnouveau.setup.registry.ModEntities;
import dev.arcanum.visualbridge.network.BridgeNetwork;
import dev.arcanum.visualbridge.common.BridgeEntities;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;

public final class ClientBootstrap {
    public static void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, BridgeConfig.SPEC);
        BridgeNetwork.CLIENT_DEBUG = DebugScreen::receive;
        dev.arcanum.visualbridge.network.GeomancyNetwork.CLIENT = GeomancyVisuals::receive;
        NeoForge.EVENT_BUS.addListener(GeomancyVisuals::tick);
        NeoForge.EVENT_BUS.addListener(GeomancyVisuals::render);
        SustainedInput.register(modBus);
        SustainedInput.STATE_CONSUMER = SustainedVisuals::receive;
        BridgeNetwork.CLIENT_SUSTAINED = SustainedInput::receive;
        NeoForge.EVENT_BUS.addListener(SustainedVisuals::tick);
        NeoForge.EVENT_BUS.addListener(SustainedVisuals::render);
        ManaSpiritVisuals.register(modBus);
        BridgeNetwork.CLIENT_MANA_PROFILE = ManaSpiritVisuals::receive;
        NeoForge.EVENT_BUS.addListener(ManaSpiritVisuals::tick);
        NeoForge.EVENT_BUS.addListener(ManaSpiritVisuals::render);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) ->
                event.registerSpriteSet(dev.arcanum.visualbridge.common.BridgeParticles.VORTEX_CLOUD.get(),
                        VortexCloudParticle.Provider::new));
        WindChannelInput.register(modBus);
        WindChannelInput.STATE_CONSUMER = WindVisuals::receive;
        BridgeNetwork.CLIENT_WIND = WindChannelInput::receive;
        NeoForge.EVENT_BUS.addListener(WindVisuals::tick);
        NeoForge.EVENT_BUS.addListener(WindVisuals::render);
        BridgeNetwork.CLIENT_TORNADO = TornadoVisuals::receive;
        NeoForge.EVENT_BUS.addListener(TornadoVisuals::tick);
        BridgeNetwork.CLIENT_IMPACT = FlightVisuals::impact;
        BridgeNetwork.CLIENT_CRUSH_MARK = FlightVisuals::crushMark;
        NeoForge.EVENT_BUS.addListener(BastionVisuals::tick);
        NeoForge.EVENT_BUS.addListener(FlightVisuals::tickClient);
        NeoForge.EVENT_BUS.addListener(FlightVisuals::renderCrushes);
        BridgeNetwork.CLIENT_ORIGINAL_RESOLVE = OriginalResolveVisuals::receive;
        BridgeNetwork.CLIENT_CAST_GESTURE = payload -> {
            var minecraft = Minecraft.getInstance();
            if (BridgeConfig.ENABLED.get() && BridgeConfig.CAST_GESTURE.get() && minecraft.level != null
                    && minecraft.level.dimension().location().equals(payload.dimension())
                    && minecraft.level.getEntity(payload.playerId()) instanceof Player player) {
                CastGesture.trigger(player, 10);
            }
        };
        // Install after Ars and delegate unsupported recipes to its standard renderer.
        // Future addons that replace this provider need explicit renderer cooperation.
        modBus.addListener(EventPriority.LOWEST, ClientBootstrap::renderers);
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BridgeEntities.BASTION_PLATE.get(), BastionPlateRenderer::new);
        event.registerEntityRenderer(ModEntities.SPELL_PROJ.get(),
                context -> new ArcanumProjectileRenderer(context, new StyledSpellRender(context)));
        var originalTexture = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                "ars_nouveau", "textures/entity/spell_proj.png");
        event.registerEntityRenderer(ModEntities.SPELL_PROJ_ARC.get(),
                context -> new ArcanumProjectileRenderer(context, new RenderSpell(context, originalTexture)));
        event.registerEntityRenderer(ModEntities.SPELL_PROJ_HOM.get(),
                context -> new ArcanumProjectileRenderer(context, new RenderSpell(context, originalTexture)));
    }
    private ClientBootstrap() {}
}
