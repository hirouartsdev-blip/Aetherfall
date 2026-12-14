package dev.aetherfall.packfixes.mixin.csa;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.packfixes.csa.CsaConfigEpoch;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Tracks CSA by spec identity; changing another mod's config does not flush it. */
@Mixin(targets = "net.neoforged.neoforge.common.ModConfigSpec$ConfigValue", remap = false)
public abstract class CsaConfigValueMutationMixin {
    @Shadow private ModConfigSpec spec;

    @WrapMethod(method = "set(Ljava/lang/Object;)V")
    private void aetherfall$set(Object value, Operation<Void> original) {
        boolean tracked = CsaConfigEpoch.beginMutation(spec);
        try {
            original.call(value);
        } finally {
            CsaConfigEpoch.endMutation(tracked);
        }
    }

    @WrapMethod(method = "clearCache()V")
    private void aetherfall$clearCache(Operation<Void> original) {
        boolean tracked = CsaConfigEpoch.beginMutation(spec);
        try {
            original.call();
        } finally {
            CsaConfigEpoch.endMutation(tracked);
        }
    }
}
