package dev.aetherfall.lwe.economy;

import dev.aetherfall.lwe.core.LweServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Liga a economia, as caravanas e a diplomacia ao jogo (um ponto só, chamado pelo {@code LivingWorld}):
 * arquivo de configuração próprio, depósito, burro de carga e comandos.
 */
public final class EconomyHooks {
    private EconomyHooks() {}

    public static void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, EconomyConfigFile.SPEC, "livingworld-economy-server.toml");
        modBus.addListener((ModConfigEvent.Loading e) -> { if (e.getConfig().getSpec() == EconomyConfigFile.SPEC) apply(); });
        modBus.addListener((ModConfigEvent.Reloading e) -> { if (e.getConfig().getSpec() == EconomyConfigFile.SPEC) apply(); });
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerStartedEvent e) -> apply());
        bus.addListener((ServerStoppedEvent e) -> CaravanWagon.clear());
        bus.addListener(PlayerInteractEvent.RightClickBlock.class, Depot::onRightClick);
        bus.addListener(EntityJoinLevelEvent.class, CaravanWagon::onJoin);
        bus.addListener(net.neoforged.neoforge.event.entity.living.LivingDeathEvent.class, Envoys::onDeath);
        bus.addListener((ServerTickEvent.Post e) -> CaravanWagon.tick(e.getServer()));
        bus.addListener((RegisterCommandsEvent e) -> EconomyCommands.register(e.getDispatcher()));
    }

    /** Passa a configuração para a simulação (ao ligar o servidor e quando o arquivo muda). */
    static void apply() {
        LweServer.get().flatMap(LweServer::sim).ifPresent(sim -> {
            try {
                sim.diplomacyService().setConfig(EconomyConfigFile.diplomacy());
                sim.caravans().setConfig(EconomyConfigFile.caravans());
            } catch (IllegalStateException notLoaded) {
                // arquivo ainda não carregado: fica o padrão até o evento de carga
            }
        });
    }
}
