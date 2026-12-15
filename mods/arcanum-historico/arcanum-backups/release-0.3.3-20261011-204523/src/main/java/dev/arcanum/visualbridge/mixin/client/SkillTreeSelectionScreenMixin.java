package dev.arcanum.visualbridge.mixin.client;

import dev.arcanum.visualbridge.client.SkillTreeIconRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Gives Arcanum's 19 school/category nodes a compact radial arrangement. */
@Pseudo
@Mixin(targets = "daripher.skilltree.client.screen.SkillTreeSelectionScreen", remap = false)
public abstract class SkillTreeSelectionScreenMixin {
    @ModifyArgs(
            method = "addSkillTreeButtons",
            at = @At(
                    value = "INVOKE",
                    target = "Ldaripher/skilltree/client/widget/SkillTreeSelectionButton;<init>(IIIILnet/minecraft/resources/ResourceLocation;)V"
            ),
            remap = false
    )
    private void arcanum$positionArcanumNodes(Args args) {
        Object idValue = args.get(4);
        if (!(idValue instanceof ResourceLocation id) || !SkillTreeIconRenderer.isArcanumTree(id)) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getWindow() == null) return;

        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        SkillTreeIconRenderer.Position position = SkillTreeIconRenderer.position(id, width, height);
        args.set(0, position.x());
        args.set(1, position.y());
    }
}
