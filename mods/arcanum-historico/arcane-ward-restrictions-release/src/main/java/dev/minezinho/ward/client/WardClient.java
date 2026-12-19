package dev.minezinho.ward.client;

import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.WardNetwork;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

public final class WardClient {
    public static void register(IEventBus bus){
        bus.addListener((EntityRenderersEvent.RegisterRenderers e)->e.registerBlockEntityRenderer(WardBlocks.TOTEM_ENTITY.get(),WardTotemRenderer::new));
        WardNetwork.viewReceiver=p->{
            var mc=Minecraft.getInstance();
            if(mc.level==null||!mc.level.dimension().location().equals(p.dimension()))return;
            WardVisuals.view(p);
            if(mc.screen instanceof WardScreen s&&s.pos().equals(p.pos()))s.update(p);
            else if(p.open())mc.setScreen(new WardScreen(p));
        };
        WardNetwork.geometryReceiver=WardVisuals::geometry;
        WardNetwork.impactReceiver=WardVisuals::impact;
        WardNetwork.transferReceiver=WardVisuals::transfer;
        WardNetwork.previewReceiver=WardVisuals::preview;
        NeoForge.EVENT_BUS.addListener(WardVisuals::tick);
        NeoForge.EVENT_BUS.addListener(WardVisuals::render);
        NeoForge.EVENT_BUS.addListener(WardManaInput::tick);
        NeoForge.EVENT_BUS.addListener(WardManaInput::use);
    }
    private WardClient(){}
}
