package dev.arcanum.irons.nomanaskill;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class NoManaSkillProgressModule {
    public static void register(IEventBus bus) {
        if (!ModList.get().isLoaded("skilltree")) return;
        bus.addListener(NoManaSkillProgressModule::network);
        NoManaSkillServer.register();
        if (FMLEnvironment.dist == Dist.CLIENT) NoManaSkillClientLifecycle.register();
    }

    private static void network(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(NoManaSkillStatePayload.TYPE, NoManaSkillStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> NoManaSkillClientState.receive(payload)));
    }

    private NoManaSkillProgressModule() {}
}
