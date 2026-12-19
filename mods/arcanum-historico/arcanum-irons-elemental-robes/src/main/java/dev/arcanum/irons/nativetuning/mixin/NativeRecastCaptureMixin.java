package dev.arcanum.irons.nativetuning.mixin;

import dev.arcanum.irons.nativetuning.NativeRecastTuningData;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Covers a native instance created before onCast but added during the original paid callback. */
@Mixin(value = PlayerRecasts.class, remap = false)
public abstract class NativeRecastCaptureMixin {
    @Shadow @Final private ServerPlayer serverPlayer;

    @Inject(method = "addRecast", at = @At("HEAD"))
    private void arcanum$captureAdded(RecastInstance instance, MagicData magic, CallbackInfoReturnable<Boolean> callback) {
        if (serverPlayer != null && magic == MagicData.getPlayerMagicData(serverPlayer))
            NativeRecastTuningData.capture(instance, serverPlayer);
    }
}
