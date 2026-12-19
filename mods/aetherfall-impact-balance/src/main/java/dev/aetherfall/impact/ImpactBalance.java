package dev.aetherfall.impact;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/** Server-authoritative impact balance. Client rendering has its own client-only entrypoint. */
@Mod(ImpactBalance.MOD_ID)
public final class ImpactBalance {
    public static final String MOD_ID = "aetherfall_impact_balance";

    public ImpactBalance(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ImpactConfig.SPEC,
                "aetherfall-impact-balance-server.toml");
        modBus.addListener(ImpactNetwork::register);
        ImpactController.register();
    }
}
