package dev.arcanum.irons.client.manafamiliar;

import dev.arcanum.irons.client.color.ManaFireballTrailParticleAtlasCache;
import dev.arcanum.irons.manafamiliar.ManaFamiliarNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.lwjgl.glfw.GLFW;

/** Client registration and the original H/P familiar controls. */
public final class ManaFamiliarClient {
    static final KeyMapping TOGGLE = new KeyMapping("key.arcanum.spirit_toggle", GLFW.GLFW_KEY_H,
            "key.categories.arcanum");
    static final KeyMapping REVEAL = new KeyMapping("key.arcanum.spirit_reveal", GLFW.GLFW_KEY_P,
            "key.categories.arcanum");

    public static void register(IEventBus modBus) {
        ManaFamiliarTexture.register(modBus);
        ManaFireballTrailParticleAtlasCache.register(modBus);
        ManaFamiliarNetwork.CLIENT_PROFILE = ManaFamiliarVisuals::receive;
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(TOGGLE);
            event.register(REVEAL);
        });
        NeoForge.EVENT_BUS.addListener(ManaFamiliarVisuals::tick);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarVisuals::render);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, RenderHandEvent.class,
                ManaFamiliarFirstPersonPose::render);
        NeoForge.EVENT_BUS.addListener(ManaFamiliarClient::onLogout);
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ManaFamiliarVisuals.clear();
        ManaFamiliarTexture.reset();
        ManaFireballTrailParticleAtlasCache.clear();
    }

    static void handleInput(Minecraft minecraft) {
        if (minecraft.screen != null || minecraft.isPaused()) return;
        while (TOGGLE.consumeClick()) ManaFamiliarNetwork.toggle();
        while (REVEAL.consumeClick()) ManaFamiliarNetwork.reveal();
    }

    public static boolean conflictsWith(KeyMapping mapping) {
        return TOGGLE.same(mapping) || REVEAL.same(mapping);
    }

    static ResourceLocation dimension() {
        return Minecraft.getInstance().level == null ? null
                : Minecraft.getInstance().level.dimension().location();
    }

    private ManaFamiliarClient() {}
}
