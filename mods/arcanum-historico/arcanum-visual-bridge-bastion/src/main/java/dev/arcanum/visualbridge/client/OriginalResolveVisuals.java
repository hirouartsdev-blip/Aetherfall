package dev.arcanum.visualbridge.client;

import dev.arcanum.visualbridge.network.OriginalResolvePayload;
import net.minecraft.client.Minecraft;

/** Discards only the Ars resolution particles tagged by the matching fire projectile. */
public final class OriginalResolveVisuals {
    private static long suppressed;
    private static long restored;
    public static long suppressedCount() { return suppressed; }
    public static long restoredCount() { return restored; }

    public static void receive(OriginalResolvePayload payload) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null
                || !minecraft.level.dimension().location().equals(payload.dimension())) return;
        if (BridgeConfig.ENABLED.get()) {
            suppressed++;
        } else {
            restored++;
            payload.original().onClientReceived(minecraft, minecraft.player);
        }
    }
    private OriginalResolveVisuals() {}
}
