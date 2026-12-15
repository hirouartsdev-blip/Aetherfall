package dev.minezinho.ward;

import dev.minezinho.ward.client.WardClient;
import dev.minezinho.ward.defense.WardDefense;
import dev.minezinho.ward.spell.WardSpells;
import dev.minezinho.ward.spell.ManaTransferHold;
import dev.minezinho.ward.crystal.WardCrystals;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;

@Mod(WardMod.MOD_ID)
public final class WardMod {
    public static final String MOD_ID="arcane_ward";
    public WardMod(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER,WardConfig.SPEC,"arcane-ward-server.toml");
        WardBlocks.register(bus); WardCrystals.register(bus); WardSpells.register(bus); WardNetwork.register(bus);
        WardCreativeTab.register(bus);
        ManaTransferHold.register();
        if (ModList.get().isLoaded("irons_restrictions"))
            dev.minezinho.ward.compat.restrictions.WardRestrictions.register();
        WardService.register(); WardDefense.register();
        if(FMLEnvironment.dist==Dist.CLIENT) WardClient.register(bus);
    }
}
