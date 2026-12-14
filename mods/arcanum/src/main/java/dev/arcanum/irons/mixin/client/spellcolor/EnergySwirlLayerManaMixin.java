package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.color.spell.SpellManaBuffers;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellLayerColors;
import io.redspace.ironsspellbooks.render.EnergySwirlLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Evasion and Charge energy shells drawn around the player use that buff's cast color. */
@Mixin(value = EnergySwirlLayer.Vanilla.class, remap = false)
public abstract class EnergySwirlLayerManaMixin {
    @Shadow(remap = false) @Final private ResourceLocation TEXTURE;

    @WrapMethod(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/player/Player;FFFFFF)V", remap = false)
    private void arcanum$swirlColor(PoseStack poses, MultiBufferSource buffers, int light, Player subject,
                                    float limbSwing, float limbAmount, float partialTick, float age,
                                    float headYaw, float headPitch, Operation<Void> original) {
        ResourceLocation effect = EnergySwirlLayer.EVASION_TEXTURE.equals(TEXTURE) ? SpellLayerColors.iron("evasion")
                : EnergySwirlLayer.CHARGE_TEXTURE.equals(TEXTURE) ? SpellLayerColors.iron("charged") : null;
        var color = SpellLayerColors.effect(subject, effect);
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
