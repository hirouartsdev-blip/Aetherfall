package dev.arcanum.irons.nativetuning.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.arcanum.irons.nativetuning.NativeTuningCasts;
import dev.arcanum.irons.nativetuning.NativeTuningContext;
import dev.arcanum.irons.nativetuning.NativeTuningPayment;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Native event, debit, cooldown and recast body execute once with a frozen server quote. */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class NativeTuningLifecycleMixin {
    @WrapMethod(method = "attemptInitiateCast", remap = false)
    private boolean arcanum$prepare(ItemStack stack, int level, Level world, Player player, CastSource source,
                                    boolean cooldown, String slot, Operation<Boolean> original) {
        var spell = (AbstractSpell) (Object) this;
        if (!NativeTuningCasts.handles(spell, source) || world.isClientSide || !(player instanceof ServerPlayer serverPlayer)
                || MagicData.getPlayerMagicData(player).isCasting())
            return original.call(stack, level, world, player, source, cooldown, slot);
        dev.arcanum.irons.tuning.TuningCastSnapshot snapshot;
        try { snapshot = NativeTuningCasts.prepare(serverPlayer, spell, level); }
        catch (IllegalArgumentException | IllegalStateException unavailable) { return false; }
        boolean started = false;
        try (var ignored = NativeTuningContext.open(snapshot, NativeTuningContext.Phase.PREPARE)) {
            started = original.call(stack, level, world, player, source, cooldown, slot);
            return started;
        } finally { if (!started) NativeTuningCasts.finish(serverPlayer, snapshot); }
    }

    @WrapMethod(method = "castSpell", remap = false)
    private void arcanum$commit(Level world, int level, ServerPlayer player, CastSource source,
                               boolean cooldown, Operation<Void> original) {
        var spell = (AbstractSpell) (Object) this;
        if (!NativeTuningCasts.handles(spell, source)) { original.call(world, level, player, source, cooldown); return; }
        if (!NativeTuningCasts.beginCommit(player)) return;
        var snapshot = NativeTuningCasts.prepared(player, spell);
        try {
            if (snapshot == null || snapshot.level() != level || world != player.level()
                    || !TuningService.validateNativeRuntime(player, snapshot)) {
                arcanum$rejectAndCancel(player); return;
            }
            try (var payment = NativeTuningPayment.open(player, snapshot)) {
                original.call(world, level, player, source, cooldown);
                NativeTuningCasts.retainRecast(player, snapshot);
            } catch (NativeTuningPayment.Rejected rejected) { arcanum$rejectAndCancel(player); }
        } finally { NativeTuningCasts.endCommit(player); }
    }

    @org.spongepowered.asm.mixin.Unique
    private static void arcanum$rejectAndCancel(ServerPlayer player) {
        NativeTuningCasts.reject(player);
        io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player, false);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                new io.redspace.ironsspellbooks.network.SyncManaPacket(MagicData.getPlayerMagicData(player)));
    }

    @WrapOperation(method = "canBeCastedBy", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getManaCost(I)I"), remap = false)
    private int arcanum$afford(AbstractSpell spell, int level, Operation<Integer> original,
                              @Local(argsOnly = true) CastSource source, @Local(argsOnly = true) Player player) {
        var snapshot = NativeTuningCasts.handles(spell, source) && player instanceof ServerPlayer serverPlayer
                ? NativeTuningCasts.prepared(serverPlayer, spell) : null;
        return snapshot != null && snapshot.level() == level ? snapshot.manaCost() : original.call(spell, level);
    }

    @WrapOperation(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getManaCost(I)I"), remap = false)
    private int arcanum$quote(AbstractSpell spell, int level, Operation<Integer> original,
                             @Local(argsOnly = true) CastSource source, @Local(argsOnly = true) ServerPlayer player) {
        if (!NativeTuningCasts.handles(spell, source)) return original.call(spell, level);
        var snapshot = NativeTuningCasts.prepared(player, spell);
        if (snapshot == null || snapshot.level() != level) NativeTuningPayment.reject();
        return snapshot.manaCost();
    }

    @WrapOperation(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;"), remap = false)
    private Event arcanum$event(IEventBus bus, Event event, Operation<Event> original,
                               @Local(argsOnly = true) CastSource source, @Local(argsOnly = true) ServerPlayer player) {
        Event result = original.call(bus, event);
        if (NativeTuningCasts.handles((AbstractSpell) (Object) this, source)) {
            var payment = NativeTuningPayment.current(player);
            if (payment == null || !(event instanceof SpellOnCastEvent)) NativeTuningPayment.reject();
            payment.approve((SpellOnCastEvent) event);
        }
        return result;
    }

    @WrapOperation(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/magic/MagicData;setMana(F)V"), remap = false)
    private void arcanum$debit(MagicData magic, float requested, Operation<Void> original,
                               @Local(argsOnly = true) CastSource source, @Local(argsOnly = true) ServerPlayer player) {
        if (!NativeTuningCasts.handles((AbstractSpell) (Object) this, source)) { original.call(magic, requested); return; }
        var payment = NativeTuningPayment.current(player);
        if (payment == null) NativeTuningPayment.reject();
        payment.beforeDebit(magic, requested); original.call(magic, requested); payment.afterDebit(magic);
    }

    @WrapOperation(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private void arcanum$effect(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                CastSource source, MagicData magic, Operation<Void> original) {
        if (NativeTuningCasts.handles(spell, source) && caster instanceof ServerPlayer player) {
            var snapshot = NativeTuningCasts.prepared(player, spell);
            var payment = NativeTuningPayment.current(player);
            if (payment == null || snapshot == null) NativeTuningPayment.reject();
            payment.beginEffect(level, source);
            try (var ignored = NativeTuningContext.open(snapshot)) { original.call(spell, world, level, caster, source, magic); }
        } else original.call(spell, world, level, caster, source, magic);
    }
}
