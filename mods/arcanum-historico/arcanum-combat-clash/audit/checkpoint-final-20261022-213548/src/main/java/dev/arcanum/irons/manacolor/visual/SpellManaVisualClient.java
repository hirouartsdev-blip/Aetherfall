package dev.arcanum.irons.manacolor.visual;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** NeoForge enqueueWork runs immediately on the main thread, including the native nested handler. */
@EventBusSubscriber(modid = "arcanum", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SpellManaVisualClient {
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> SpellManaVisualNetwork.CLIENT_VISUAL = SpellManaVisualClient::receive);
    }
    private static void receive(SpellManaVisualPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        var connection = minecraft.getConnection();
        if (connection == null) return;
        if (!minecraft.isSameThread()) throw new IllegalStateException("Native visual dispatch must run on the main thread");
        var original = payload.decodeOriginal(connection.registryAccess());
        var dimension = minecraft.level == null ? null : minecraft.level.dimension().location();
        SpellManaVisuals.dispatch(payload, dimension, () -> connection.handleCustomPayload(original));
    }
    private SpellManaVisualClient() { }
}
