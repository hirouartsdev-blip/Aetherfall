package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellBuffColors;
import dev.arcanum.irons.manacolor.spell.buff.SpellBuffParticleOptions;
import dev.arcanum.irons.manacolor.spell.buff.SpellBuffTargetColors;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import java.util.Map;

@Mixin(LivingEntity.class)
public abstract class SpellBuffTargetColorMixin implements SpellBuffTargetColors {
    @Unique private Map<ResourceLocation, ManaCastColor> arcanum$buffSnapshots = Map.of();
    @Override public Map<ResourceLocation, ManaCastColor> arcanum$getBuffSnapshots() { return arcanum$buffSnapshots; }
    @Override public void arcanum$setBuffSnapshots(Map<ResourceLocation, ManaCastColor> colors) { arcanum$buffSnapshots = Map.copyOf(colors); }
    @WrapMethod(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z")
    private boolean arcanum$applyBuff(MobEffectInstance effect, Entity source, Operation<Boolean> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        SpellBuffColors.markApplication(self, effect);
        boolean result = original.call(effect, source);
        SpellBuffColors.synchronizeIfChanged(self);
        return result;
    }
    @WrapMethod(method = "forceAddEffect")
    private void arcanum$applyForcedBuff(MobEffectInstance effect, Entity source, Operation<Void> original) {
        LivingEntity self = (LivingEntity) (Object) this;
        SpellBuffColors.markApplication(self, effect);
        original.call(effect, source);
        SpellBuffColors.synchronizeIfChanged(self);
    }
    @WrapMethod(method = "removeEffect")
    private boolean arcanum$removeBuff(Holder<MobEffect> effect, Operation<Boolean> original) {
        boolean result = original.call(effect);
        SpellBuffColors.synchronizeIfChanged((LivingEntity) (Object) this);
        return result;
    }
    @WrapMethod(method = "removeAllEffects")
    private boolean arcanum$removeBuffs(Operation<Boolean> original) {
        boolean result = original.call();
        SpellBuffColors.synchronizeIfChanged((LivingEntity) (Object) this);
        return result;
    }
    @WrapMethod(method = "tickEffects")
    private void arcanum$syncExpiredBuffs(Operation<Void> original) {
        original.call();
        SpellBuffColors.synchronizeIfChanged((LivingEntity) (Object) this);
    }
    @WrapOperation(method = "tickEffects", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void arcanum$ambientBuff(Level world, ParticleOptions options, double x, double y, double z,
                                      double dx, double dy, double dz, Operation<Void> original) {
        if (options instanceof SpellBuffParticleOptions wrapper) {
            try (var ignored = SpellManaColorContext.push(wrapper.color())) { original.call(world, wrapper.original(), x, y, z, dx, dy, dz); }
        } else original.call(world, options, x, y, z, dx, dy, dz);
    }
}
