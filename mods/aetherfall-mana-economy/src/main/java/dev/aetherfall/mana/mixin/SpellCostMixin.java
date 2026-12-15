package dev.aetherfall.mana.mixin;
import dev.aetherfall.mana.cost.SpellCosts;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=AbstractSpell.class,remap=false)
public abstract class SpellCostMixin {
    @Inject(method="getManaCost",at=@At("HEAD"),cancellable=true,remap=false)
    private void aetherfall$baseCost(int level,CallbackInfoReturnable<Integer> cir) {
        SpellCosts.quote((AbstractSpell)(Object)this,level).ifPresent(cir::setReturnValue);
    }
}
