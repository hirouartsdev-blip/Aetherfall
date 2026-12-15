package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import io.redspace.ironsspellbooks.entity.spells.comet.Comet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures player RGB on the server when an Iron magic projectile receives its owner. */
@Mixin(Projectile.class)
public abstract class ProjectileOwnerManaColorCaptureMixin {
    @Inject(method = "setOwner(Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void arcanum$captureOwnerManaColor(Entity owner, CallbackInfo ci) {
        Object projectile = this;
        if (!(projectile instanceof Comet)
                || !(this instanceof ManaCastColorCarrier carrier)
                || !(owner instanceof ServerPlayer player)
                || carrier.arcanum$getManaCastColor().isPresent()) return;

        Level level = ((Entity) (Object) this).level();
        if (!(level instanceof ServerLevel serverLevel)) return;

        ManaColorProfileStore.get(serverLevel.getServer()).ensureColor(player.getUUID())
                .ifPresent(rgb -> carrier.arcanum$setManaCastColor(new ManaCastColor(player.getUUID(), rgb)));
    }
}
