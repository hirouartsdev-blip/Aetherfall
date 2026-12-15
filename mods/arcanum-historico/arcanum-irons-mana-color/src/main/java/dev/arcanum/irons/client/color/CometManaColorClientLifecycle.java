package dev.arcanum.irons.client.color;

import io.redspace.ironsspellbooks.entity.spells.comet.Comet;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/** Client cleanup for dynamic Comet frames on entity removal, resource reload, and logout. */
public final class CometManaColorClientLifecycle {
    public static void register(IEventBus modBus) {
        modBus.addListener(CometManaColorClientLifecycle::registerReloadListener);
        NeoForge.EVENT_BUS.addListener(CometManaColorClientLifecycle::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(CometManaColorClientLifecycle::onLogout);
    }

    private static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        ResourceManagerReloadListener listener = ignored -> CometManaTextureAdapter.clear();
        event.registerReloadListener(listener);
    }

    private static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide && event.getEntity() instanceof Comet) {
            CometManaTextureAdapter.releaseEntity(event.getEntity().getUUID());
        }
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CometManaTextureAdapter.clear();
    }

    private CometManaColorClientLifecycle() {}
}
