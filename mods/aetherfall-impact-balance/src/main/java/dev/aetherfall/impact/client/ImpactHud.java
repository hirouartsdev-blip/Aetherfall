package dev.aetherfall.impact.client;

import dev.aetherfall.impact.ImpactBalance;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Five-pixel experience-bar styling, reduced to the hunger bar's 81 GUI pixels. */
public final class ImpactHud {
    public static final int WIDTH = 81;
    public static final int HEIGHT = 5;
    private static final ResourceLocation LAYER =
            ResourceLocation.fromNamespaceAndPath(ImpactBalance.MOD_ID, "impact_meter");

    static void registerLayers(RegisterGuiLayersEvent event) {
        // XP renders before health, so its hook still sees the reset height counters (39).
        // Experience text renders after air and Iron's mana layer; their occupied heights are final here.
        event.registerAbove(VanillaGuiLayers.EXPERIENCE_LEVEL, LAYER, ImpactHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        int percent = ImpactClientState.percent();
        if (percent <= 0 || !ImpactClientConfig.SHOW_METER.get() || minecraft.options.hideGui
                || minecraft.screen != null || minecraft.player == null || minecraft.level == null
                || minecraft.getConnection() == null || !minecraft.player.isAlive()
                || minecraft.player.isSpectator()) {
            return;
        }

        int x = Math.clamp(graphics.guiWidth() / 2 - WIDTH / 2 + ImpactClientConfig.HORIZONTAL_OFFSET.get(),
                0, Math.max(0, graphics.guiWidth() - WIDTH));
        // Keep the small meter above extra hearts, armor, air, and mana anchored above hunger.
        // The 64-pixel minimum also clears the transient selected-item text above the hotbar.
        int baseline = Math.max(64, Math.max(minecraft.gui.leftHeight, minecraft.gui.rightHeight) + 8);
        int y = Math.clamp(graphics.guiHeight() - baseline + ImpactClientConfig.VERTICAL_OFFSET.get(),
                0, Math.max(0, graphics.guiHeight() - HEIGHT));

        // Pixel rectangles avoid a resource-pack-dependent texture or another GUI atlas sprite.
        graphics.fill(x, y, x + WIDTH, y + HEIGHT, 0xFF10130F);
        graphics.fill(x + 1, y + 1, x + WIDTH - 1, y + 2, 0xFF42493B);
        graphics.fill(x + 1, y + 2, x + WIDTH - 1, y + 4, 0xFF252D24);

        // Reserve the final pixel for 100%, so 99% does not appear completely full.
        int fill = Math.clamp((WIDTH - 2) * percent / 100, 1, WIDTH - 2);
        if (fill > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + fill, y + 2, 0xFFFFD174);
            graphics.fill(x + 1, y + 2, x + 1 + fill, y + 3, 0xFFF69822);
            graphics.fill(x + 1, y + 3, x + 1 + fill, y + 4, 0xFFB65B15);
        }

        // Small dark notches preserve the segmented XP-bar silhouette at this shorter width.
        for (int offset = 9; offset < WIDTH - 1; offset += 9) {
            graphics.fill(x + offset, y, x + offset + 1, y + 2, 0xFF10130F);
            graphics.fill(x + offset, y + 3, x + offset + 1, y + HEIGHT, 0xFF10130F);
        }
    }

    private ImpactHud() {}
}
