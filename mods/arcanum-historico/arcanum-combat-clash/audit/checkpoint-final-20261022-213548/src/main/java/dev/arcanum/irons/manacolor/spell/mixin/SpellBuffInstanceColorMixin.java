package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellBuffColorCarrier;
import dev.arcanum.irons.manacolor.spell.buff.SpellBuffColors;
import dev.arcanum.irons.manacolor.spell.buff.SpellBuffParticleOptions;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Optional;

@Mixin(MobEffectInstance.class)
public abstract class SpellBuffInstanceColorMixin implements SpellBuffColorCarrier {
    @Shadow private MobEffectInstance hiddenEffect;
    @Unique private Optional<ManaCastColor> arcanum$buffColor = Optional.empty();
    @Override public Optional<ManaCastColor> arcanum$getBuffColor() { return arcanum$buffColor == null ? Optional.empty() : arcanum$buffColor; }
    @Override public void arcanum$setBuffColor(ManaCastColor color) { arcanum$buffColor = Optional.ofNullable(color); }
    @Override public MobEffectInstance arcanum$getHiddenManaEffect() { return hiddenEffect; }
    @Inject(method = "<init>(Lnet/minecraft/core/Holder;IIZZZLnet/minecraft/world/effect/MobEffectInstance;)V", at = @At("RETURN"))
    private void arcanum$captureBuff(Holder<MobEffect> effect, int duration, int amplifier, boolean ambient, boolean visible,
                                     boolean icon, MobEffectInstance hidden, CallbackInfo callback) {
        SpellManaColorContext.current().ifPresent(this::arcanum$setBuffColor);
    }
    @Inject(method = "<init>(Lnet/minecraft/world/effect/MobEffectInstance;)V", at = @At("RETURN"))
    private void arcanum$copyBuff(MobEffectInstance source, CallbackInfo callback) {
        arcanum$setBuffColor(((SpellBuffColorCarrier) source).arcanum$getBuffColor().orElse(null));
    }
    @Inject(method = "setDetailsFrom", at = @At("RETURN"))
    private void arcanum$promoteHidden(MobEffectInstance source, CallbackInfo callback) {
        arcanum$setBuffColor(((SpellBuffColorCarrier) source).arcanum$getBuffColor().orElse(null));
    }
    @WrapMethod(method = "update")
    private boolean arcanum$updateSource(MobEffectInstance incoming, Operation<Boolean> original) {
        MobEffectInstance self = (MobEffectInstance) (Object) this;
        boolean replaces = incoming.getAmplifier() > self.getAmplifier()
                || incoming.getAmplifier() == self.getAmplifier() && !self.isInfiniteDuration()
                && (incoming.isInfiniteDuration() || incoming.getDuration() > self.getDuration());
        boolean result = original.call(incoming);
        if (replaces) arcanum$setBuffColor(((SpellBuffColorCarrier) incoming).arcanum$getBuffColor().orElse(null));
        return result;
    }
    @WrapMethod(method = "tick")
    private boolean arcanum$tickBuff(LivingEntity target, Runnable updated, Operation<Boolean> original) {
        var color = arcanum$getBuffColor();
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { return original.call(target, updated); }
        }
        return original.call(target, updated);
    }
    @Inject(method = "getParticleOptions", at = @At("RETURN"), cancellable = true)
    private void arcanum$ambientSource(CallbackInfoReturnable<ParticleOptions> result) {
        if (result.getReturnValue() == null) return;
        arcanum$getBuffColor().ifPresent(color -> result.setReturnValue(new SpellBuffParticleOptions(result.getReturnValue(), color)));
    }
    @Inject(method = "save", at = @At("RETURN"))
    private void arcanum$saveChain(CallbackInfoReturnable<Tag> result) {
        if (result.getReturnValue() instanceof CompoundTag tag) SpellBuffColors.writeChain((MobEffectInstance) (Object) this, tag);
    }
    @Inject(method = "load", at = @At("RETURN"))
    private static void arcanum$loadChain(CompoundTag tag, CallbackInfoReturnable<MobEffectInstance> result) {
        if (result.getReturnValue() != null) SpellBuffColors.readChain(result.getReturnValue(), tag);
    }
}
