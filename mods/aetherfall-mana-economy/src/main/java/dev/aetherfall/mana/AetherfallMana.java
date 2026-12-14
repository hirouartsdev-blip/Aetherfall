package dev.aetherfall.mana;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.bus.api.IEventBus;
@Mod("aetherfall_mana")
public final class AetherfallMana {
    public AetherfallMana(IEventBus bus,ModContainer container){container.registerConfig(ModConfig.Type.SERVER,ManaConfig.SPEC,"aetherfall-mana-server.toml");DayRestSystem.register();ManaEconomy.register();ManaSync.register(bus);}
}
