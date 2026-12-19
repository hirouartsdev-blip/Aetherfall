package dev.aetherfall.expeditions.client;
import dev.aetherfall.expeditions.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
@EventBusSubscriber(modid=ExpeditionMod.ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ExpeditionClient {
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){e.registerEntityRenderer(PortalEntity.TYPE.get(),ExpeditionPortalRenderer::new);}
}
