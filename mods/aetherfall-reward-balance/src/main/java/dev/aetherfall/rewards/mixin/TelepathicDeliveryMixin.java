package dev.aetherfall.rewards.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.rewards.DropAccounting;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(targets="dev.shadowsoffire.apotheosis.affix.effect.TelepathicAffix",remap=false)
public class TelepathicDeliveryMixin {
    @WrapMethod(method="drops(Lnet/neoforged/neoforge/event/entity/living/LivingDropsEvent;)V")
    private static void rewards$afterBalance(LivingDropsEvent event,Operation<Void> original){
        var pending=DropAccounting.PENDING.get();if(pending!=null)pending.add(()->original.call(event));else original.call(event);
    }
}
