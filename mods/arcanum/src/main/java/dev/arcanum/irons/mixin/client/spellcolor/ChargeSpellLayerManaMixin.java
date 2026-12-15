package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.color.spell.SpellManaBuffers;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellLayerColors;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import io.redspace.ironsspellbooks.render.ChargeSpellLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/** Lightning Lance / Magic, Poison and Fire Arrow held in the hand while charging. */
@Mixin(value = ChargeSpellLayer.Vanilla.class, remap = false)
public abstract class ChargeSpellLayerManaMixin {
    @WrapMethod(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", remap = false)
    private void arcanum$chargeColor(PoseStack poses, MultiBufferSource buffers, int light, LivingEntity subject,
                                     float limbSwing, float limbAmount, float partialTick, float age,
                                     float headYaw, float headPitch, Operation<Void> original) {
        var data = ClientMagicData.getSyncedSpellData(subject);
        var color = data.isCasting() ? SpellLayerColors.casting(subject, data.getCastingSpellId())
                : java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty();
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
