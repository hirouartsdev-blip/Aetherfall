package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.color.spell.SpellManaBuffers;
import dev.arcanum.irons.client.color.spell.SpellManaRenderEligibility;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityDispatcherSpellManaColorMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void arcanum$coloredSpell(EntityRenderer<?> renderer, Entity effect, float yaw, float partialTick,
                                     PoseStack pose, MultiBufferSource buffers, int light, Operation<Void> original) {
        var snapshot = SpellManaRenderEligibility.accepts(effect) ? SpellEffectColors.colorFor(effect) : java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty();
        if (snapshot.isEmpty()) { original.call(renderer, effect, yaw, partialTick, pose, buffers, light); return; }
        try (var ignored = SpellManaColorContext.push(snapshot.get())) {
            original.call(renderer, effect, yaw, partialTick, pose, new SpellManaBuffers(buffers, snapshot.get()), light);
        }
    }
}
