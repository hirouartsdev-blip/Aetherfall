package dev.arcanum.irons.client.color.spell;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class SpellManaRenderLifecycle {
    public static void register(IEventBus modBus) {
        modBus.addListener(SpellManaRenderLifecycle::reload);
        NeoForge.EVENT_BUS.addListener(SpellManaRenderLifecycle::logout);
    }
    private static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) ignored -> clear());
    }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut ignored) { clear(); }
    private static void clear() {
        SpellManaBuffers.clear(); SpellManaTextures.clear(); IronsableEffectOwners.clear();
    }
    private SpellManaRenderLifecycle() {}
}
