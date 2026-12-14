package dev.arcanum.irons.mixin.client.armedguard;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.arcanum.irons.armedguard.ArmedGuardModule;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps normal right-click casting for staves while reserving plain blade use for weapon guard. */
@Pseudo
@Mixin(targets = "net.spell_engine.client.input.SpellHotbar", remap = false)
public abstract class SpellEngineBladeUseKeyMixin {
    @ModifyExpressionValue(
        method = "update(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/client/Options;)Z",
        at = @At(value = "FIELD", target = "Lnet/spell_engine/config/ClientConfig;spellHotbarUseKey:Z"),
        require = 0, remap = false)
    private boolean arcanum$reserveBladeUse(boolean original, LocalPlayer player, Options options) {
        return original && (player == null || !ArmedGuardModule.isEligibleWeapon(player.getMainHandItem()));
    }
}
