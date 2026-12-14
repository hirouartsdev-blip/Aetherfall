package dev.arcanum.irons.manacolor.spell;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid = "arcanum", value = Dist.CLIENT)
public final class SpellManaColorClientEvents {
    @SubscribeEvent public static void disconnected(ClientPlayerNetworkEvent.LoggingOut event) { SpellCastColors.clearAll(); }
    private SpellManaColorClientEvents() { }
}
