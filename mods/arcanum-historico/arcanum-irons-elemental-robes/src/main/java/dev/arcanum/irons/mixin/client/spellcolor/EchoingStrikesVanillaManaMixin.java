package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.color.spell.SpellManaBuffers;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.EchoingStrikesLayerColors;
import io.redspace.ironsspellbooks.render.EchoingStrikesHologramLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

/** Decorates only the native translucent magical copy, preserving the normal player's renderer. */
@Mixin(value = EchoingStrikesHologramLayer.Vanilla.class, remap = false)
public abstract class EchoingStrikesVanillaManaMixin {
    @WrapMethod(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/player/Player;FFFFFF)V", remap = false)
    private void arcanum$echoingLayer(PoseStack poses, MultiBufferSource buffers, int light, Player subject,
                                      float limbSwing, float limbAmount, float partialTick, float age,
                                      float headYaw, float headPitch, Operation<Void> original) {
        var color = EchoingStrikesLayerColors.snapshot(subject);
        if (color.isEmpty()) {
            original.call(poses, buffers, light, subject, limbSwing, limbAmount, partialTick, age, headYaw, headPitch);
            return;
        }
        try (var ignored = SpellManaColorContext.push(color.get())) {
            original.call(poses, new SpellManaBuffers(buffers, color.get()), light, subject,
                    limbSwing, limbAmount, partialTick, age, headYaw, headPitch);
        }
    }
}
