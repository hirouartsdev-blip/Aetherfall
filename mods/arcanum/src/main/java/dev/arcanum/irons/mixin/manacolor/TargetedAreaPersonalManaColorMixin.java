package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manacolor.ManaVertexColorAdapter;
import io.redspace.ironsspellbooks.entity.spells.target_area.TargetedAreaEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/** Captures personal RGB into TargetedAreaEntity's existing synchronized/persistent DATA_COLOR. */
@Mixin(value = TargetedAreaEntity.class, remap = false)
abstract class TargetedAreaPersonalManaColorMixin {
    @Inject(method = "setOwner", at = @At("TAIL"), remap = false)
    private void arcanum$applyPersonalManaColor(@Nullable Entity owner, CallbackInfo ci) {
        if (dev.arcanum.irons.manacolor.spell.SpellManaColorContext.suppressed()) return; // blood magic keeps native color
        Entity caster = owner;
        if (owner instanceof Projectile projectile) caster = projectile.getOwner();
        if (!(caster instanceof ServerPlayer player)) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;

        TargetedAreaEntity area = (TargetedAreaEntity) (Object) this;
        ManaVertexColorAdapter.snapshotPersonalRgb(player.getUUID(), ManaColorProfileStore.get(server))
                .ifPresent(area::setColor);
    }
}
