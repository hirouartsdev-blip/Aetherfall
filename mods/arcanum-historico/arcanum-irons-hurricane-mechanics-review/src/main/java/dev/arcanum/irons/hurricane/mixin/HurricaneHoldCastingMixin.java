package dev.arcanum.irons.hurricane.mixin;

import dev.arcanum.irons.hurricane.HurricaneCastController;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps only an authenticated held hurricane open; the controller owns release and payment. */
@Mixin(value = MagicData.class, remap = false)
public abstract class HurricaneHoldCastingMixin {
    @Shadow private ServerPlayer serverPlayer;
    @Shadow private int castDurationRemaining;

    @Inject(method = "handleCastDuration", at = @At("HEAD"), cancellable = true, remap = false)
    private void arcanum$holdHurricaneDuration(CallbackInfo callback) {
        MagicData magic = (MagicData) (Object) this;
        if (serverPlayer != null && magic.getCastSource() == CastSource.SPELLBOOK
                && castDurationRemaining <= 1 && HurricaneCastController.isCharging(serverPlayer, magic))
            callback.cancel();
    }
}
