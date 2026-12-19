package dev.arcanum.irons.client.armedguard;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Compact blue XP-style guard load, separate from the orange physical-impact meter. */
final class ArmedGuardHud {
    static final int WIDTH = 81;
    static final int HEIGHT = 5;
    static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.EXPERIENCE_LEVEL,
                ResourceLocation.fromNamespaceAndPath("arcanum", "armed_guard"), ArmedGuardHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ArmedGuardClientConfig.SHOW_METER.get() || minecraft.options.hideGui || minecraft.screen != null
                || minecraft.player == null || minecraft.level == null || !minecraft.player.isAlive()
                || minecraft.player.isSpectator()) return;
        var state = ArmedGuardClient.snapshot(minecraft.player.getUUID());
        if (state == null || !state.payload().unlocked()) return;
        var payload = state.payload();
        if (!payload.guarding() && payload.load() <= 0 && payload.brokenTicks() <= 0) return;
        int x = Math.clamp(graphics.guiWidth() / 2 - WIDTH / 2 + ArmedGuardClientConfig.HORIZONTAL_OFFSET.get(),
                0, Math.max(0, graphics.guiWidth() - WIDTH));
        // Mana, extra hearts, armor and air have finalized their occupied heights at this layer.
        // Eight pixels above ImpactHud leaves a three-pixel gap between its default orange meter and this one.
        int baseline = Math.max(64, Math.max(minecraft.gui.leftHeight, minecraft.gui.rightHeight) + 8) + 8;
        int y = Math.clamp(graphics.guiHeight() - baseline + ArmedGuardClientConfig.VERTICAL_OFFSET.get(),
                0, Math.max(0, graphics.guiHeight() - HEIGHT));
        graphics.fill(x, y, x + WIDTH, y + HEIGHT, 0xFF061530);
        graphics.fill(x + 1, y + 1, x + WIDTH - 1, y + 2, 0xFF254772);
        graphics.fill(x + 1, y + 2, x + WIDTH - 1, y + 4, 0xFF10284B);
        float ratio = Math.clamp(payload.load() / payload.capacity(), 0, 1);
        int fill = ratio >= 1 ? WIDTH - 2 : Math.min(WIDTH - 3, (int) ((WIDTH - 2) * ratio));
        if (fill > 0) {
            boolean flash = payload.brokenTicks() > 0 && minecraft.player.tickCount % 10 < 5;
            graphics.fill(x + 1, y + 1, x + 1 + fill, y + 2, flash ? 0xFFD5EDFF : 0xFF69C8FF);
            graphics.fill(x + 1, y + 2, x + 1 + fill, y + 3, flash ? 0xFF75BCFF : 0xFF087CFF);
            graphics.fill(x + 1, y + 3, x + 1 + fill, y + 4, 0xFF0343D7);
        }
        for (int offset = 9; offset < WIDTH - 1; offset += 9) {
            graphics.fill(x + offset, y, x + offset + 1, y + 2, 0xFF061530);
            graphics.fill(x + offset, y + 3, x + offset + 1, y + HEIGHT, 0xFF061530);
        }
    }

    private ArmedGuardHud() {}
}
