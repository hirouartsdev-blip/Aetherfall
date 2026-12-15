package dev.aetherfall.mana.mixin;
import dev.aetherfall.mana.cost.SpellCosts;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** These five installed Chronomancy classes override getManaCost and never call the superclass. */
@Pseudo
@Mixin(targets={"com.chronomancy.spell.AcceleratedZoneSpell","com.chronomancy.spell.TimeDilationFieldSpell","com.chronomancy.spell.RewindSpell","com.chronomancy.spell.TemporalStasisBeamSpell","com.chronomancy.spell.TimePiercingNeedleSpell"},remap=false)
public abstract class ChronomancyCostMixin {
    @Inject(method="getManaCost",at=@At("HEAD"),cancellable=true,remap=false)
    private void aetherfall$overrideCost(int level,CallbackInfoReturnable<Integer> cir) {
        SpellCosts.quote((AbstractSpell)(Object)this,level).ifPresent(cir::setReturnValue);
    }
}
