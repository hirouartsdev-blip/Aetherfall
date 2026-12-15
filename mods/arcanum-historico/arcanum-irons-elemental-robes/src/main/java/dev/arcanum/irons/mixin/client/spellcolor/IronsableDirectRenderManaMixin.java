package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.client.color.spell.IronsableEffectOwners;
import dev.arcanum.irons.client.color.spell.SpellManaBuffers;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import java.util.Iterator;

/** Native callbacks render outside EntityRenderDispatcher; per-state vertex wrappers keep each caster isolated. */
@Pseudo
@Mixin(targets = {"com.ironsable.client.ChainRenderer", "com.ironsable.client.GlueRenderer", "com.ironsable.client.GraspRenderer", "com.ironsable.client.BarrierRenderer"}, remap = false)
public abstract class IronsableDirectRenderManaMixin {
    @WrapMethod(method = "onRenderLevel", remap = false)
    private static void arcanum$drawScope(RenderLevelStageEvent event, Operation<Void> original) {
        try (var ignored = IronsableEffectOwners.begin()) { original.call(event); }
        finally { SpellManaBuffers.flushSprites(); }
    }
    @WrapOperation(method = "onRenderLevel", at = @At(value = "INVOKE", target = "Ljava/util/Iterator;next()Ljava/lang/Object;", remap = false), remap = false, require = 0)
    private static Object arcanum$selectState(Iterator<?> iterator, Operation<Object> original) {
        Object state = original.call(iterator);
        IronsableEffectOwners.select(state);
        return state;
    }
    @ModifyArg(method = "onRenderLevel", at = @At(value = "INVOKE", target = "Lcom/ironsable/client/ChainRenderer;drawChain(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;I[Lnet/minecraft/world/phys/Vec3;D)V", remap = false), index = 1, remap = false, require = 0)
    private static VertexConsumer arcanum$chain(VertexConsumer original) { return IronsableEffectOwners.chain(original); }
    @ModifyArg(method = "onRenderLevel", at = @At(value = "INVOKE", target = "Lcom/ironsable/client/GlueRenderer;drawTube(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/Vec3;FZ)V", remap = false), index = 1, remap = false, require = 0)
    private static VertexConsumer arcanum$glue(VertexConsumer original) { return IronsableEffectOwners.color(original); }
    @ModifyArg(method = "onRenderLevel", at = @At(value = "INVOKE", target = "Lcom/ironsable/client/GraspRenderer;drawColumn(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/Vec3;)V", remap = false), index = 1, remap = false, require = 0)
    private static VertexConsumer arcanum$grasp(VertexConsumer original) { return IronsableEffectOwners.color(original); }
    @ModifyArg(method = "onRenderLevel", at = @At(value = "INVOKE", target = "Lcom/ironsable/client/BarrierRenderer;drawFilm(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/Vec3;D)V", remap = false), index = 1, remap = false, require = 0)
    private static VertexConsumer arcanum$film(VertexConsumer original) { return IronsableEffectOwners.color(original); }
    @ModifyArg(method = "onRenderLevel", at = @At(value = "INVOKE", target = "Lcom/ironsable/client/BarrierRenderer;drawGrid(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/Vec3;D)V", remap = false), index = 1, remap = false, require = 0)
    private static VertexConsumer arcanum$grid(VertexConsumer original) { return IronsableEffectOwners.color(original); }
}
