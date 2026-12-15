package dev.arcanum.irons.client.combatclash.slam;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Shows only confirmed charge; the normal jump key is displayed with the player's actual binding. */
final class GroundSlamHud {
    static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.EXPERIENCE_LEVEL, ResourceLocation.fromNamespaceAndPath("arcanum", "jump_charge"), (g, delta) -> {
            Minecraft m = Minecraft.getInstance();
            if (m.player == null || m.screen != null || m.options.hideGui || !GroundSlamClient.isCharging(m.player)) return;
            int width = Math.min(120, g.guiWidth() - 16), x = (g.guiWidth() - width) / 2;
            int y = Math.max(24, g.guiHeight() - Math.max(88, Math.max(m.gui.leftHeight, m.gui.rightHeight) + 33));
            float progress = GroundSlamClient.progress(m.player, delta.getGameTimeDeltaPartialTick(false));
            g.fill(x - 1, y - 1, x + width + 1, y + 7, 0xDD000000);
            g.fill(x, y, x + width, y + 6, 0xFF1B2116);
            g.fill(x + 1, y + 1, x + 1 + Math.round((width - 2) * progress), y + 5, progress >= 1 ? 0xFFFFDF65 : 0xFF92B84A);
            g.drawCenteredString(m.font, Component.translatable("hud.arcanum.slam.charge", m.options.keyJump.getTranslatedKeyMessage()),
                    x + width / 2, y - 13, 0xFFF2E9C7);
        });
    }
    private GroundSlamHud() {}
}
