package dev.arcanum.irons.spells.crush.client;

import dev.arcanum.irons.spells.ArcanumEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Own client hook; adding Crush does not modify the frozen Fireball client registration. */
@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CrushSpellClient {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArcanumEntities.CRUSH.get(), ArcanumCrushRenderer::new);
    }
    private CrushSpellClient() { }
}
