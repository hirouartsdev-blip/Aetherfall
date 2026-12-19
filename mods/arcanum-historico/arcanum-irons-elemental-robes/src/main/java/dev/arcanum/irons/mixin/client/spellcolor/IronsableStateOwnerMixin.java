package dev.arcanum.irons.mixin.client.spellcolor;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.client.color.spell.IronsableEffectOwners;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import java.util.Map;

@Pseudo
@Mixin(targets = {"com.ironsable.net.ChainState", "com.ironsable.net.GlueState", "com.ironsable.net.GraspState", "com.ironsable.net.BarrierState"}, remap = false)
public abstract class IronsableStateOwnerMixin {
    @WrapOperation(method = "refresh", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", remap = false), remap = false, require = 0)
    private static Object arcanum$rememberOwner(Map<?, ?> map, Object key, Object value, Operation<Object> original) {
        Object previous = original.call(map, key, value);
        IronsableEffectOwners.remember(value, key);
        return previous;
    }
}
