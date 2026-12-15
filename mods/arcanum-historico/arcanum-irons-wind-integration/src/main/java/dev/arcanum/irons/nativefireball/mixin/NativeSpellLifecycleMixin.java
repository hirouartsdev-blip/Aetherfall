package dev.arcanum.irons.nativefireball.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativefireball.NativeFireballBridge;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Scoped metadata around the ORIGINAL Iron operations. No mana override or copied cast body. */
@Mixin(AbstractSpell.class)
public abstract class NativeSpellLifecycleMixin {
    @Unique private boolean arcanum$isNativeBook(CastSource source) {
        return source == CastSource.SPELLBOOK && NativeFireballBridge.ID.equals(((AbstractSpell) (Object) this).getSpellResource());
    }

    @WrapMethod(method = "attemptInitiateCast", remap = false)
    private boolean arcanum$prepareBook(ItemStack stack, int level, Level world, Player player, CastSource source,
                                        boolean cooldown, String slot, Operation<Boolean> original) {
        if (!arcanum$isNativeBook(source) || world.isClientSide || !(player instanceof ServerPlayer serverPlayer)
                || MagicData.getPlayerMagicData(serverPlayer).isCasting())
            return original.call(stack, level, world, player, source, cooldown, slot);
        var spell = (AbstractSpell) (Object) this;
        dev.arcanum.irons.tuning.TuningCastSnapshot snapshot;
        try { snapshot = TuningService.prepareCast(serverPlayer, NativeFireballBridge.ID, level, spell.getManaCost(level)); }
        catch (IllegalArgumentException | IllegalStateException invalidBook) {
            serverPlayer.displayClientMessage(Component.literal("Não foi possível conjurar usando o grimório equipado."), true);
            return false;
        }
        boolean started = false;
        try {
            // Native canBeCastedBy, events, animations and price remain unchanged.
            started = original.call(stack, level, world, player, source, cooldown, slot);
            return started;
        } finally {
            if (!started) NativeFireballBridge.clear(serverPlayer, snapshot);
        }
    }

    @WrapMethod(method = "castSpell", remap = false)
    private void arcanum$completeBook(Level world, int level, ServerPlayer player, CastSource source,
                                      boolean cooldown, Operation<Void> original) {
        if (!arcanum$isNativeBook(source)) { original.call(world, level, player, source, cooldown); return; }
        if (!NativeFireballBridge.beginCommit(player)) return;
        var snapshot = NativeFireballBridge.prepared(player);
        try {
            if (snapshot == null || snapshot.level() != level || world != player.level()
                    || !TuningService.validateFinish(player, snapshot)) {
                NativeFireballBridge.reject(player);
                return;
            }
            // Exactly one original SpellOnCastEvent, native debit, cooldown and packets.
            original.call(world, level, player, source, cooldown);
        } finally {
            NativeFireballBridge.clear(player, snapshot);
            NativeFireballBridge.endCommit(player);
        }
    }

    @WrapOperation(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private void arcanum$postDebitParameters(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                             CastSource source, MagicData magic, Operation<Void> original) {
        if (arcanum$isNativeBook(source) && caster instanceof ServerPlayer player) {
            try (var ignored = NativeFireballBridge.openEffect(player)) {
                original.call(spell, world, level, caster, source, magic);
            }
        } else original.call(spell, world, level, caster, source, magic);
    }

    @WrapMethod(method = "onServerCastComplete", remap = false)
    private void arcanum$finishBook(Level world, int level, LivingEntity caster, MagicData magic, boolean cancelled,
                                    Operation<Void> original) {
        if (!NativeFireballBridge.ID.equals(((AbstractSpell) (Object) this).getSpellResource())
                || !(caster instanceof ServerPlayer player)) {
            original.call(world, level, caster, magic, cancelled); return;
        }
        var snapshot = NativeFireballBridge.prepared(player);
        boolean rejected = NativeFireballBridge.consumeRejection(player);
        try { original.call(world, level, caster, magic, cancelled || rejected); }
        finally { NativeFireballBridge.clear(player, snapshot); }
    }
}
