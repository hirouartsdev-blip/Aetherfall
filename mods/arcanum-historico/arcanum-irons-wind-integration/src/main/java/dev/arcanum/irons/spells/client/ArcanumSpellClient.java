package dev.arcanum.irons.spells.client;

import dev.arcanum.irons.spells.ArcanumEntities;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Called by the core only on the client distribution. UI registration lives in its own package. */
public final class ArcanumSpellClient {
    public static void register(IEventBus bus) { bus.addListener(ArcanumSpellClient::renderers); }
    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArcanumEntities.FIREBALL.get(), ArcanumFireballRenderer::new);
    }
    private ArcanumSpellClient() { }
}
