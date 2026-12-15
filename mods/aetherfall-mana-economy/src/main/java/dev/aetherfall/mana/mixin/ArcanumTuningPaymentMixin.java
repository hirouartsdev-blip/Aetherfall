package dev.aetherfall.mana.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
/** Applies only while approving the native server event, before its single original debit. */
@Pseudo
@Mixin(targets="dev.arcanum.irons.nativetuning.NativeTuningPayment",remap=false)
public abstract class ArcanumTuningPaymentMixin {
    @WrapOperation(method="approve",at=@At(value="INVOKE",target="Ldev/arcanum/irons/tuning/TuningCastSnapshot;manaCost()I"),remap=false)
    private int aetherfall$approvedPrice(TuningCastSnapshot snapshot,Operation<Integer> original,@Local(argsOnly=true) SpellOnCastEvent event) {
        return event.getManaCost()>=0?event.getManaCost():original.call(snapshot);
    }
}
