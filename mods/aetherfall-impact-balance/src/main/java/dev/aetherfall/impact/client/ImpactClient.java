package dev.aetherfall.impact.client;

import dev.aetherfall.impact.ImpactBalance;
import dev.aetherfall.impact.ImpactNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;

/** FML loads this entrypoint only on the physical client, after the common entrypoint. */
@Mod(value = ImpactBalance.MOD_ID, dist = Dist.CLIENT)
public final class ImpactClient {
    public ImpactClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ImpactClientConfig.SPEC,
                "aetherfall-impact-balance-client.toml");
        ImpactNetwork.CLIENT_STATE = ImpactClientState::receive;
        modBus.addListener(ImpactHud::registerLayers);
        NeoForge.EVENT_BUS.addListener(ImpactClientState::login);
        NeoForge.EVENT_BUS.addListener(ImpactClientState::logout);
        NeoForge.EVENT_BUS.addListener(ImpactClientState::clonePlayer);
        NeoForge.EVENT_BUS.addListener(ImpactClientState::joinLevel);
        NeoForge.EVENT_BUS.addListener(ImpactClientState::tick);
    }
}
