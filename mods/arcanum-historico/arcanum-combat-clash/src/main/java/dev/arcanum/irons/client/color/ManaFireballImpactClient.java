package dev.arcanum.irons.client.color;

import dev.arcanum.irons.manacolor.ManaFireballImpactPayload;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import io.redspace.ironsspellbooks.player.ClientSpellCastHelper;
import net.minecraft.client.Minecraft;

/** Executes Iron's original particle counts, positions and providers with an explicit captured RGB. */
public final class ManaFireballImpactClient {
    public static void receive(ManaFireballImpactPayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(payload.dimension())) return;
        // This scope begins inside the network's enqueued client task, never around enqueueWork.
        try (var ignored = ManaFireballTrailColorContext.push(payload.color().rgb())) {
            ClientSpellCastHelper.handleClientboundFieryExplosion(payload.position(), payload.radius());
        }
    }
    private ManaFireballImpactClient() {}
}
