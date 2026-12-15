package dev.arcanum.irons.tuning.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.arcanum.irons.tuning.TuningKnowledgeGate;
import dev.arcanum.irons.tuning.TuningService;
import net.minecraft.network.chat.Component;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Guard original Iron entry/commit operations without replacing their event, price or payment body. */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class TreeKnowledgeGateMixin {
    @Inject(method = "attemptInitiateCast", at = @At("HEAD"), cancellable = true)
    private void arcanum$knowledgeBeforeInitiation(ItemStack stack, int level, Level world, Player player,
            CastSource source, boolean cooldown, String slot, CallbackInfoReturnable<Boolean> result) {
        if (source != CastSource.SPELLBOOK || world.isClientSide || !(player instanceof ServerPlayer serverPlayer)) return;
        // Iron handles an active cast here by cancelling it. Revoked access must not block that cancellation.
        if (MagicData.getPlayerMagicData(serverPlayer).isCasting()) return;
        if (!TuningKnowledgeGate.check(serverPlayer, ((AbstractSpell) (Object) this).getSpellResource(), true))
            result.setReturnValue(false);
    }

    @Inject(method = "castSpell", at = @At("HEAD"), cancellable = true)
    private void arcanum$knowledgeBeforeCommit(Level world, int level, ServerPlayer player,
            CastSource source, boolean cooldown, CallbackInfo result) {
        arcanum$guardCommit(player, source, result);
    }

    @Inject(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/magic/MagicData;setMana(F)V"), cancellable = true)
    private void arcanum$knowledgeAfterEvent(Level world, int level, ServerPlayer player,
            CastSource source, boolean cooldown, CallbackInfo result) {
        arcanum$guardCommit(player, source, result);
    }

    @Inject(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), cancellable = true)
    private void arcanum$knowledgeBeforeEffect(Level world, int level, ServerPlayer player,
            CastSource source, boolean cooldown, CallbackInfo result) {
        arcanum$guardCommit(player, source, result);
    }

    @org.spongepowered.asm.mixin.Unique
    private void arcanum$guardCommit(ServerPlayer player, CastSource source, CallbackInfo result) {
        if (source != CastSource.SPELLBOOK) return;
        var spellId = ((AbstractSpell) (Object) this).getSpellResource();
        var snapshot = TuningService.currentCast(player);
        boolean requiresSnapshot = TuningService.NATIVE_FIREBALL_ID.equals(spellId);
        boolean validIdentity = snapshot == null ? !requiresSnapshot : (snapshot.spellId().equals(spellId)
                && TuningService.validateCastState(player, snapshot));
        if (!TuningKnowledgeGate.check(player, spellId, true)
                || !validIdentity) {
            if (!validIdentity) player.displayClientMessage(Component.literal("O grimório foi alterado durante a conjuração."), true);
            TuningKnowledgeGate.rejectedCommit(player);
            result.cancel();
        }
    }

    @WrapMethod(method = "onServerCastComplete", remap = false)
    private void arcanum$knowledgeCompletion(Level world, int level, LivingEntity caster, MagicData magic,
            boolean cancelled, Operation<Void> original) {
        boolean rejected = caster instanceof ServerPlayer player && TuningKnowledgeGate.consumeRejection(player);
        original.call(world, level, caster, magic, cancelled || rejected);
    }
}
