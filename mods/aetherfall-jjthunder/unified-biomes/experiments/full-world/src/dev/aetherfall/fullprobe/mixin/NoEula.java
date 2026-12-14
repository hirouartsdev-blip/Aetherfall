package dev.aetherfall.fullprobe.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="net.minecraft.server.Eula",remap=false)
public final class NoEula {
    @Inject(method="readFile",at=@At("HEAD"),remap=false)
    private void aetherfall$noEula(CallbackInfoReturnable<Boolean> callback){throw new IllegalStateException("EULA processing forbidden in private full-world fixture");}
}
