package dev.arcanum.irons.manafamiliar;

import dev.arcanum.irons.client.manafamiliar.ManaFamiliarClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

/** Single explicit bootstrap hook for the isolated familiar port. */
public final class ManaFamiliarModule {
    public static void register(IEventBus modBus) {
        modBus.addListener(ManaFamiliarNetwork::register);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarController::login);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarController::respawn);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarController::dimension);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarController::tracking);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarController::tick);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarController::logout);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarController::stop);
        if (FMLEnvironment.dist == Dist.CLIENT) ManaFamiliarClient.register(modBus);
    }

    private ManaFamiliarModule() {}
}
