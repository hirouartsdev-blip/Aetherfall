package dev.arcanum.irons.mixin;

import dev.arcanum.irons.spells.ArcanumFireballSpell;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The native method is final; this alias resolves only our spell to the installed native icon. */
@Mixin(AbstractSpell.class)
public abstract class ArcanumSpellIconMixin {
    @Inject(method = "getSpellIconResource", at = @At("HEAD"), cancellable = true, remap = false)
    private void arcanum$nativeFireballIcon(CallbackInfoReturnable<ResourceLocation> result) {
        if ((Object) this instanceof ArcanumFireballSpell) {
            result.setReturnValue(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "textures/gui/spell_icons/fireball.png"));
        }
    }
}
