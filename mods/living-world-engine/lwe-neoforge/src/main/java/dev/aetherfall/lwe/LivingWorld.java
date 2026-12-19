package dev.aetherfall.lwe;

import dev.aetherfall.lwe.core.LweCommands;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.gametest.LweGameTests;
import dev.aetherfall.lwe.world.DefinitionsLoader;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(LivingWorld.MOD_ID)
public final class LivingWorld {
    public static final String MOD_ID = "livingworld";
    public static final Logger LOG = LoggerFactory.getLogger("LivingWorld");

    public LivingWorld(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, LweConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, dev.aetherfall.lwe.core.LweClientConfig.SPEC);
        container.registerConfig(ModConfig.Type.SERVER, dev.aetherfall.lwe.beast.BeastConfig.SPEC, "livingworld-beasts-server.toml");
        LweEntities.register(modBus);
        dev.aetherfall.lwe.block.LweBlocks.register(modBus);
        dev.aetherfall.lwe.economy.EconomyHooks.register(modBus, container); // economia, caravanas e diplomacia
        modBus.addListener((ModConfigEvent.Reloading e) -> {
            if (e.getConfig().getSpec() == LweConfig.SPEC) LweServer.get().ifPresent(LweServer::reloadConfig);
        });
        modBus.addListener((RegisterGameTestsEvent e) -> e.register(LweGameTests.class));

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener((AddReloadListenerEvent e) -> e.addListener(new DefinitionsLoader()));
        bus.addListener((RegisterCommandsEvent e) -> LweCommands.register(e.getDispatcher()));
        // Mundo vivo: conversa com os NPCs, pedidos ao jogador e a crônica.
        dev.aetherfall.lwe.talk.TalkModule.register(bus);
        // Combate tático: formações, escudo, besteiros, bando Goblin, Ogro e Simply Swords (opcional).
        dev.aetherfall.lwe.combat.CombatEvents.register(bus);
        // Travessuras dos Goblins: alvo único, casa do jogador por pistas e a festa Goblin (item 13.3).
        container.registerConfig(ModConfig.Type.SERVER, dev.aetherfall.lwe.goblin.GoblinConfig.SPEC, "livingworld-goblins-server.toml");
        dev.aetherfall.lwe.goblin.Goblins.register(bus);
        // Cultura dos ogros (caça, pesca com lança, banquete) e música em grupo (festa, feira, funeral, banda na rua).
        dev.aetherfall.lwe.culture.CultureModule.register(bus);
        bus.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (!e.getEntity().level().isClientSide())
                dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::herder).ifPresent(h -> h.onDeath(e));
        });
        // Naves: módulo opcional, só com Create Aeronautics + Simulated + Sable instalados.
        if (dev.aetherfall.lwe.compat.AeronauticsCompat.present()) {
            LOG.info("Living World: Create Aeronautics encontrado, naves ativas");
            bus.addListener((RegisterCommandsEvent e) -> { dev.aetherfall.lwe.ship.aero.ShipCommands.register(e.getDispatcher()); dev.aetherfall.lwe.ship.aero.RopeLab.register(e.getDispatcher()); });
            bus.addListener((ServerTickEvent.Post e) -> { dev.aetherfall.lwe.ship.aero.AeroShips.tick(e.getServer()); dev.aetherfall.lwe.ship.aero.RopeLab.tick(e.getServer()); dev.aetherfall.lwe.ship.aero.FreeRope.tick(e.getServer()); });
            bus.addListener(dev.aetherfall.lwe.ship.aero.FreeRope::onRightClick);
            // Contrato de escolta: o jogador a bordo de uma nave em serviço ("/contrato aceitar") e os abates dele.
            bus.addListener((RegisterCommandsEvent e) -> {
                dev.aetherfall.lwe.ship.aero.ShipContract.register(e.getDispatcher());
                dev.aetherfall.lwe.ship.aero.ShipTrade.register(e.getDispatcher()); // "/mercador": comprar e vender na nave do mercador
            });
            bus.addListener(dev.aetherfall.lwe.ship.aero.ShipContract::onDeath);
            bus.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> dev.aetherfall.lwe.ship.aero.AeroShips.start(e.getServer()));
            bus.addListener((ServerStoppedEvent e) -> dev.aetherfall.lwe.ship.aero.AeroShips.clear());
        }
        bus.addListener((ServerStartingEvent e) -> LweServer.start(e.getServer()));
        dev.aetherfall.lwe.beast.BeastWorld.init(bus); // feras do Ice and Fire (opcional)
        // Depois de um /reload (jogador nulo) as receitas novas já estão no servidor.
        bus.addListener((OnDatapackSyncEvent e) -> {
            if (e.getPlayer() == null) LweServer.get().ifPresent(LweServer::rebuildFoodBook);
        });
        bus.addListener((ServerStoppingEvent e) -> LweServer.stop());
        bus.addListener((ServerStoppedEvent e) -> LweServer.stop());
        bus.addListener((ServerTickEvent.Post e) -> LweServer.get().ifPresent(LweServer::tick));
        bus.addListener((LevelEvent.Save e) -> {
            if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) {
                LweServer.get().ifPresent(LweServer::markDirty);
            }
        });
    }
}
