package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.client.color.spell.SpellManaBuffers;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.EchoingStrikesLayerColors;
import io.redspace.ironsspellbooks.entity.mobs.abstract_spell_casting_mob.AbstractSpellCastingMob;
import io.redspace.ironsspellbooks.render.EchoingStrikesHologramLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import software.bernie.geckolib.cache.object.BakedGeoModel;

/** The Geo layer owns this rerender; the mob's normal body pass receives its original buffers. */
@Mixin(value = EchoingStrikesHologramLayer.Geo.class, remap = false)
public abstract class EchoingStrikesGeoManaMixin {
    @WrapMethod(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lio/redspace/ironsspellbooks/entity/mobs/abstract_spell_casting_mob/AbstractSpellCastingMob;Lsoftware/bernie/geckolib/cache/object/BakedGeoModel;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;FII)V", remap = false)
    private void arcanum$echoingLayer(PoseStack poses, AbstractSpellCastingMob subject, BakedGeoModel model,
                                      RenderType type, MultiBufferSource buffers, VertexConsumer vertices,
                                      float partialTick, int light, int overlay, Operation<Void> original) {
        var color = EchoingStrikesLayerColors.snapshot(subject);
        if (color.isEmpty()) {
            original.call(poses, subject, model, type, buffers, vertices, partialTick, light, overlay);
            return;
        }
        try (var ignored = SpellManaColorContext.push(color.get())) {
            original.call(poses, subject, model, type, new SpellManaBuffers(buffers, color.get()), vertices,
                    partialTick, light, overlay);
        }
    }
}
