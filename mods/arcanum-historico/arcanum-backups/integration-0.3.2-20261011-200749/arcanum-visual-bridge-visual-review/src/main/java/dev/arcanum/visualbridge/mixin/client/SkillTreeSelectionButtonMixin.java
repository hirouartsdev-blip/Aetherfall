package dev.arcanum.visualbridge.mixin.client;

import dev.arcanum.visualbridge.client.SkillTreeIconRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces SkillTree's missing Arcanum PNG lookup with live Ars glyph item sprites. */
@Pseudo
@Mixin(targets = "daripher.skilltree.client.widget.SkillTreeSelectionButton", remap = false)
public abstract class SkillTreeSelectionButtonMixin {
    @Shadow @Final private ResourceLocation skillTreeId;

    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true, remap = false)
    private void arcanum$renderGlyphIcon(GuiGraphics graphics, CallbackInfo callback) {
        if (!SkillTreeIconRenderer.isArcanumTree(skillTreeId)) return;

        AbstractWidget button = (AbstractWidget) (Object) this;
        int x = button.getX();
        int y = button.getY();
        int tint = SkillTreeIconRenderer.color(skillTreeId);
        int border = button.isHoveredOrFocused() ? 0xFFF6E5A4 : tint;
        int centerX = x + 9;
        int centerY = y + 9;
        circle(graphics, centerX, centerY, 9, border);
        circle(graphics, centerX, centerY, 7, 0xF0181C24);

        var glyph = SkillTreeIconRenderer.glyphStack(skillTreeId);
        if (!glyph.isEmpty()) {
            graphics.pose().pushPose();
            graphics.pose().translate(centerX - 6, centerY - 6, 0);
            graphics.pose().scale(.75F, .75F, 1);
            graphics.renderItem(glyph, 0, 0);
            graphics.pose().popPose();
        } else {
            // Keep the badge intentional even if a glyph item is unavailable.
            graphics.fill(centerX - 1, centerY - 5, centerX + 2, centerY + 4, border);
            graphics.fill(centerX - 4, centerY - 1, centerX + 5, centerY + 2, border);
            graphics.fill(centerX - 3, centerY - 3, centerX + 4, centerY + 4, 0xFF1A1B26);
            graphics.fill(centerX - 1, centerY - 2, centerX + 2, centerY + 3, border);
        }
        callback.cancel();
    }

    private static void circle(GuiGraphics graphics, int cx, int cy, int radius, int color) {
        for (int dx = -radius; dx <= radius; dx++) {
            int halfHeight = (int) Math.floor(Math.sqrt(radius * radius - dx * dx));
            graphics.fill(cx + dx, cy - halfHeight, cx + dx + 1, cy + halfHeight + 1, color);
        }
    }
}
