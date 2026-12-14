package dev.arcanum.irons.nativetuning.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativetuning.NativeTuningCasts;
import dev.arcanum.irons.nativetuning.NativeTuningContext;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.network.casting.CancelCastPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = CancelCastPacket.class, remap = false)
public abstract class NativeTuningCancellationMixin {
    @WrapOperation(method = "cancelCast", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onServerCastComplete(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;Z)V"), remap = false)
    private static void arcanum$cancel(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                       MagicData magic, boolean cancelled, Operation<Void> original) {
        var snapshot = caster instanceof ServerPlayer player && NativeTuningCasts.handles(spell, magic.getCastSource())
                ? NativeTuningCasts.prepared(player, spell) : null;
        if (caster instanceof ServerPlayer player) NativeTuningCasts.consumeRejection(player);
        try {
            if (snapshot != null) {
                try (var ignored = NativeTuningContext.open(snapshot, NativeTuningContext.Phase.COMPLETE)) { original.call(spell, world, level, caster, magic, cancelled); }
            } else original.call(spell, world, level, caster, magic, cancelled);
        } finally { if (snapshot != null) NativeTuningCasts.finish((ServerPlayer) caster, snapshot); }
    }
}
