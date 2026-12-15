package dev.arcanum.irons.manacolor.spell.mixin;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellEffectColorCarrier;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Optional;

/** Trait adds no global data-accessor IDs; only whitelisted magic effect instances can carry color. */
@Mixin(Entity.class)
public abstract class SpellEffectEntityColorMixin implements SpellEffectColorCarrier {
    @Unique private Optional<ManaCastColor> arcanum$spellEffectColor = Optional.empty();
    @Override public Optional<ManaCastColor> arcanum$getSpellEffectColor() { return arcanum$spellEffectColor; }
    @Override public void arcanum$setSpellEffectColor(ManaCastColor color) {
        if (color != null && !SpellEffectColors.mayCarrySnapshot((Entity) (Object) this)) return;
        arcanum$spellEffectColor = Optional.ofNullable(color);
    }
    @Inject(method = "saveWithoutId", at = @At("RETURN"))
    private void arcanum$saveSnapshot(CompoundTag tag, CallbackInfoReturnable<CompoundTag> result) { SpellEffectColors.save((Entity) (Object) this, result.getReturnValue()); }
    @Inject(method = "load", at = @At("RETURN"))
    private void arcanum$loadSnapshot(CompoundTag tag, CallbackInfo callback) { SpellEffectColors.load((Entity) (Object) this, tag); }
}
