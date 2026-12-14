package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellBuffColorCarrier;
import io.redspace.ironsspellbooks.effect.ISyncedMobEffect;
import io.redspace.ironsspellbooks.player.ClientPlayerEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Iron's visual buff dispatcher runs outside vanilla effect ticking; attribute/body logic stays native. */
@Mixin(value = ClientPlayerEvents.class, remap = false)
public abstract class SpellBuffClientTickMixin {
    @WrapOperation(method = "onClientEntityTick", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/effect/ISyncedMobEffect;clientTick(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/effect/MobEffectInstance;)V"), remap = false)
    private static void arcanum$buffVisualSource(ISyncedMobEffect effect, LivingEntity target, MobEffectInstance instance,
                                                  Operation<Void> original) {
        var color = ((SpellBuffColorCarrier) instance).arcanum$getBuffColor();
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(effect, target, instance); }
        } else original.call(effect, target, instance);
    }
}
