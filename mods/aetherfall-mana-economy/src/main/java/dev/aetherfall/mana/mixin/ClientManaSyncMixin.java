package dev.aetherfall.mana.mixin;

import dev.aetherfall.mana.client.ClientManaState;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientMagicData.class, remap = false)
public abstract class ClientManaSyncMixin {
    @Inject(method = "setMana", at = @At("TAIL"), remap = false)
    private static void aetherfall$keepAuthoritativeFraction(int value, CallbackInfo info) {
        ClientManaState.afterNativeSync(value);
    }
}
