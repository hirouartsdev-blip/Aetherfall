package dev.aetherfall.golems.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.aetherfall.golems.client.LevitateClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Mãos em primeira pessoa: levitando ou conjurando com o cajado, nós desenhamos o braço com o cajado apontado para a
 * mira. Entra aqui (e não no evento da mão) porque o Player Animator corta a mão do vanilla durante as animações.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/player/LocalPlayer;I)V"))
    private void aethergolems$hands(ItemInHandRenderer r, float partial, PoseStack ps, MultiBufferSource.BufferSource buf, LocalPlayer p, int light,
                                    Operation<Void> original) {
        if (!LevitateClient.ownHands(p)) { original.call(r, partial, ps, buf, p, light); return; }
        LevitateClient.drawHands(ps, buf, light, partial);
        buf.endBatch();
    }
}
