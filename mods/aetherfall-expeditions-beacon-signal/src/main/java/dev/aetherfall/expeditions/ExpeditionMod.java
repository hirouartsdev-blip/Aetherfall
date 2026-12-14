package dev.aetherfall.expeditions;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
@Mod(ExpeditionMod.ID)
public final class ExpeditionMod {
    public static final String ID="aetherfall_expeditions";
    public ExpeditionMod(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, ExpeditionConfig.SPEC);
        PortalEntity.TYPES.register(bus);
        NeoForge.EVENT_BUS.register(new ExpeditionEvents());
    }
}
