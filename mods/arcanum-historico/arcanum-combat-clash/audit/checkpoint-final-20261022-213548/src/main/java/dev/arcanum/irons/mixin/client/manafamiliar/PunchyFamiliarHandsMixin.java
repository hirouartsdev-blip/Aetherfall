package dev.arcanum.irons.mixin.client.manafamiliar;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.arcanum.irons.client.manafamiliar.ManaFamiliarFirstPersonPose;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Punchy renders before RenderHandEvent; yield only the empty-hand pet frame to the native skin hands. */
@Pseudo
@Mixin(targets = "punchy.client.render.PunchyArmRenderer", remap = false)
public abstract class PunchyFamiliarHandsMixin {
    @Inject(method = "renderFirstPerson(Lnet/minecraft/client/renderer/ItemInHandRenderer;Lnet/minecraft/client/player/LocalPlayer;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void arcanum$yieldPetHands(ItemInHandRenderer renderer, LocalPlayer player,
                                             float partialTick, PoseStack pose, MultiBufferSource buffers,
                                             int light, CallbackInfo callback) {
        if (ManaFamiliarFirstPersonPose.ownsPetHands(partialTick)) callback.cancel();
    }
}
