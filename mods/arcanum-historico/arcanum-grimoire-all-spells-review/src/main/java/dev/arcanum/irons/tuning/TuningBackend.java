package dev.arcanum.irons.tuning;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Register once from the central Arcanum mod constructor; this review library has no competing @Mod. */
public final class TuningBackend {
    public static void register(IEventBus modBus) {
        ArcanumTuningComponents.register(modBus);
        modBus.addListener(TuningNetwork::register);
        NeoForge.EVENT_BUS.addListener(TuningBackend::logout);
        NeoForge.EVENT_BUS.addListener(TuningBackend::stopped);
        NeoForge.EVENT_BUS.addListener(TuningBackend::tick);
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) { TuningService.clearPlayer(event.getEntity().getUUID()); }
    private static void stopped(ServerStoppedEvent event) { TuningService.clearAll(); }
    private static void tick(ServerTickEvent.Post event) { TuningService.tick(event.getServer()); }
    private TuningBackend() {}
}
