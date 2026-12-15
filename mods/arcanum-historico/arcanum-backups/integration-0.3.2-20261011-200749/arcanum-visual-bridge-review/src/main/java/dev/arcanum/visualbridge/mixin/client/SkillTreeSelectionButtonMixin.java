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

        graphics.fill(x, y, x + 19, y + 19, border);
        graphics.fill(x + 1, y + 1, x + 18, y + 18, 0xE81C1821);
        graphics.fill(x + 2, y + 2, x + 17, y + 3, tint);
        graphics.renderItem(SkillTreeIconRenderer.glyphStack(skillTreeId), x + 1, y + 1);
        callback.cancel();
    }
}
