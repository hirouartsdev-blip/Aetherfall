package dev.arcanum.irons.nativetuning.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativetuning.NativeTuningCasts;
import dev.arcanum.irons.nativetuning.NativeTuningContext;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The dispatcher reaches overridden channel/completion methods and the real native mana check. */
@Mixin(value = MagicManager.class, remap = false)
public abstract class NativeTuningDispatcherMixin {
    @WrapOperation(method = "lambda$tick$0", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private void arcanum$channel(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                 MagicData magic, Operation<Void> original) {
        var snapshot = caster instanceof ServerPlayer player && NativeTuningCasts.handles(spell, magic.getCastSource())
                ? NativeTuningCasts.prepared(player, spell) : null;
        if (caster instanceof ServerPlayer player && NativeTuningCasts.handles(spell, magic.getCastSource())) {
            if (snapshot == null || !TuningService.validateNativeRuntime(player, snapshot)) {
                io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player, false); return;
            }
            try (var ignored = NativeTuningContext.open(snapshot, NativeTuningContext.Phase.CHANNEL)) { original.call(spell, world, level, caster, magic); }
        } else original.call(spell, world, level, caster, magic);
    }

    @WrapOperation(method = "lambda$tick$0", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getManaCost(I)I"), remap = false)
    private int arcanum$channelAfford(AbstractSpell spell, int level, Operation<Integer> original,
                                     @com.llamalad7.mixinextras.sugar.Local ServerPlayer player) {
        var magic = MagicData.getPlayerMagicData(player);
        var snapshot = NativeTuningCasts.handles(spell, magic.getCastSource()) ? NativeTuningCasts.prepared(player, spell) : null;
        return snapshot != null && snapshot.level() == level ? snapshot.manaCost() : original.call(spell, level);
    }

    @WrapOperation(method = "lambda$tick$0", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onServerCastComplete(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;Z)V"), remap = false)
    private void arcanum$completed(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                   MagicData magic, boolean cancelled, Operation<Void> original) {
        var snapshot = caster instanceof ServerPlayer player && NativeTuningCasts.handles(spell, magic.getCastSource())
                ? NativeTuningCasts.prepared(player, spell) : null;
        boolean rejected = caster instanceof ServerPlayer player && NativeTuningCasts.consumeRejection(player);
        try {
            if (snapshot != null) {
                try (var ignored = NativeTuningContext.open(snapshot, NativeTuningContext.Phase.COMPLETE)) { original.call(spell, world, level, caster, magic, cancelled || rejected); }
            } else original.call(spell, world, level, caster, magic, cancelled || rejected);
        } finally { if (snapshot != null) NativeTuningCasts.finish((ServerPlayer) caster, snapshot); }
    }

    @WrapMethod(method = "addCooldown", remap = false)
    private void arcanum$cooldown(ServerPlayer player, AbstractSpell spell, CastSource source, Operation<Void> original) {
        var snapshot = NativeTuningCasts.handles(spell, source) ? NativeTuningCasts.prepared(player, spell) : null;
        if (snapshot == null && NativeTuningCasts.handles(spell, source)) snapshot = NativeTuningCasts.recast(player, spell.getSpellResource());
        if (snapshot != null) {
            try (var ignored = NativeTuningContext.open(snapshot, NativeTuningContext.Phase.COOLDOWN)) { original.call(player, spell, source); }
        } else original.call(player, spell, source);
    }
}
