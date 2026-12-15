package dev.aetherfall.impact.mixin;

import dev.aetherfall.impact.ImpactConfig;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only the automatic player launcher is replaced; the separate mob launcher remains intact. */
@Pseudo
@Mixin(targets = "dev.leo.ragdollreactions.physics.ReactionLauncher", remap = false)
public abstract class ReactionLauncherMixin {
    @Inject(method = "launch(Lnet/minecraft/server/level/ServerPlayer;JLorg/joml/Vector3d;)Lorg/joml/Vector3d;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void aetherfall$replaceAutomaticPlayerReaction(ServerPlayer player, long tick,
            Vector3d velocity, CallbackInfoReturnable<Vector3d> callback) {
        if (ImpactConfig.enabled()) callback.setReturnValue(null);
    }
}
