package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.color.spell.SpellManaBuffers;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellLayerColors;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import io.redspace.ironsspellbooks.player.SpinAttackType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.SpinAttackEffectLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Burning Dash: Iron's swaps the vanilla riptide spin texture for a spell texture. Recolor only spell spins,
 * never the plain trident riptide.
 */
@Mixin(SpinAttackEffectLayer.class)
public abstract class SpinAttackLayerManaMixin {
    @WrapMethod(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V")
    private void arcanum$spinColor(PoseStack poses, MultiBufferSource buffers, int light, LivingEntity subject,
                                   float limbSwing, float limbAmount, float partialTick, float age,
                                   float headYaw, float headPitch, Operation<Void> original) {
        SpinAttackType type = ClientMagicData.getSyncedSpellData(subject).getSpinAttackType();
        var color = type == null || type.textureId().equals(SpinAttackType.RIPTIDE.textureId())
                ? java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty() : SpellLayerColors.caster(subject);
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
