package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manacolor.ManaVertexColorAdapter;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.spells.TargetAreaCastData;
import io.redspace.ironsspellbooks.spells.fire.ScorchSpell;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Colors Scorch's ownerless targeting marker from the caster while leaving its owner semantics unchanged. */
@Mixin(value = ScorchSpell.class, remap = false)
abstract class ScorchTargetAreaManaColorMixin {
    @Inject(
            method = "checkPreCastConditions(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)Z",
            at = @At("RETURN"),
            remap = false
    )
    private void arcanum$colorTargetingMarker(
            Level level,
            int spellLevel,
            LivingEntity caster,
            MagicData magicData,
            CallbackInfoReturnable<Boolean> result
    ) {
        if (!result.getReturnValueZ() || !(level instanceof ServerLevel serverLevel)
                || !(caster instanceof ServerPlayer player)
                || !(magicData.getAdditionalCastData() instanceof TargetAreaCastData castData)) return;

        ManaVertexColorAdapter.snapshotPersonalRgb(player.getUUID(),
                        ManaColorProfileStore.get(serverLevel.getServer()))
                .ifPresent(rgb -> castData.getCastingEntity().setColor(rgb));
    }
}
