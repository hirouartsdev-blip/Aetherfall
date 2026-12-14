package dev.aetherfall.packfixes.mixin.csa;

import dev.aetherfall.packfixes.csa.CsaConfigEpoch;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "createstructuresarise.config.CreateStructuresAriseServerConfig", remap = false)
public abstract class CsaConfigRegistrationMixin {
    @Shadow @Final public static ModConfigSpec SPEC;

    @Inject(method = "<clinit>", at = @At("TAIL"), require = 1)
    private static void aetherfall$registerSpec(CallbackInfo callback) {
        CsaConfigEpoch.registerSpec(SPEC);
    }
}
