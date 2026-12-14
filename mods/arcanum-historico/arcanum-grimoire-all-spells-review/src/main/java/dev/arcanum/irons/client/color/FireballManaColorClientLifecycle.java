package dev.arcanum.irons.client.color;

import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/** One client bootstrap call registers texture cleanup for reload, entity removal, and logout. */
public final class FireballManaColorClientLifecycle {
    public static void register(IEventBus modBus) {
        modBus.addListener(FireballManaColorClientLifecycle::registerReloadListener);
        NeoForge.EVENT_BUS.addListener(FireballManaColorClientLifecycle::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(FireballManaColorClientLifecycle::onLogout);
    }

    private static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        ResourceManagerReloadListener listener = ignored -> FireballManaTextureAdapter.clear();
        event.registerReloadListener(listener);
    }

    private static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) FireballManaTextureAdapter.releaseEntity(event.getEntity().getUUID());
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        FireballManaTextureAdapter.clear();
    }

    private FireballManaColorClientLifecycle() {}
}
