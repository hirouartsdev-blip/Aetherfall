package dev.arcanum.irons.nativetuning.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativetuning.NativeTuningCasts;
import dev.arcanum.irons.nativetuning.NativeTuningContext;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ICastDataSerializable;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Finish/timeout callbacks keep their original first-cast values even after editing the book. */
@Mixin(value = PlayerRecasts.class, remap = false)
public abstract class NativeTuningRecastMixin {
    @WrapOperation(method = "triggerRecastComplete", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onRecastFinished(Lnet/minecraft/server/level/ServerPlayer;Lio/redspace/ironsspellbooks/capabilities/magic/RecastInstance;Lio/redspace/ironsspellbooks/capabilities/magic/RecastResult;Lio/redspace/ironsspellbooks/api/spells/ICastDataSerializable;)V"), remap = false)
    private void arcanum$finishRecast(AbstractSpell spell, ServerPlayer player, RecastInstance instance,
                                     RecastResult result, ICastDataSerializable data, Operation<Void> original) {
        var snapshot = dev.arcanum.irons.nativetuning.NativeRecastTuningData.snapshot(player, instance);
        if (snapshot == null) snapshot = NativeTuningCasts.recast(player, spell.getSpellResource());
        if (snapshot == null) snapshot = NativeTuningCasts.prepared(player, spell);
        try {
            if (snapshot != null) {
                try (var ignored = NativeTuningContext.open(snapshot)) { original.call(spell, player, instance, result, data); }
            } else original.call(spell, player, instance, result, data);
        } finally { NativeTuningCasts.finishedRecast(player, spell.getSpellResource()); }
    }
}
