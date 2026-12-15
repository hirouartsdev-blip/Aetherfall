package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures the authoritative personal RGB in every native MagicFireball constructor path. */
@Mixin(value = MagicFireball.class, remap = false)
public abstract class NativeFireballManaColorCaptureMixin {
    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At("TAIL"), remap = false)
    private void arcanum$captureNativeCastColor(Level level, LivingEntity caster, CallbackInfo ci) {
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel) || !(caster instanceof ServerPlayer player)
                || !(this instanceof ManaCastColorCarrier carrier)) return;
        ManaColorProfileStore.get(serverLevel.getServer()).ensureColor(player.getUUID())
                .ifPresent(rgb -> carrier.arcanum$setManaCastColor(new ManaCastColor(player.getUUID(), rgb)));
    }
}
