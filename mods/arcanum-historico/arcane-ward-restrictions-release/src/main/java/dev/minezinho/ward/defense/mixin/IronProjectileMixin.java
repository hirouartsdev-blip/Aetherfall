package dev.minezinho.ward.defense.mixin;

import dev.minezinho.ward.defense.WardDefense;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iron's changes homing velocity inside tick, then resolves hits before travel.
 * Guard the call site, including subclasses overriding handleHitDetection. */
@Mixin(value=AbstractMagicProjectile.class,remap=false)
abstract class IronProjectileMixin {
    @Inject(method="tick",at=@At(value="INVOKE",target="Lio/redspace/ironsspellbooks/entity/spells/AbstractMagicProjectile;handleHitDetection()V"),cancellable=true)
    private void ward$beforeHitDetection(CallbackInfo ci) {
        if (WardDefense.beforeProjectileCollision((Entity)(Object)this)) ci.cancel();
    }

    @Inject(method="onHit",at=@At("HEAD"),cancellable=true)
    private void ward$beforeImpact(HitResult hit,CallbackInfo ci) {
        if (WardDefense.blockProjectileImpact((Entity)(Object)this,hit)) ci.cancel();
    }
}
