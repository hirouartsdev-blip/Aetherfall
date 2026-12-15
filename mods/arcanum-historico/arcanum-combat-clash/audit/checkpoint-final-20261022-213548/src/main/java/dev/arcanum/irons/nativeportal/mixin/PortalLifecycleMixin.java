package dev.arcanum.irons.nativeportal.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.nativeportal.PortalCastBridge;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningCatalog;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Retains Iron's original debit and recast lifecycle; only first-placement size is captured. */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class PortalLifecycleMixin {
    @Unique private boolean arcanum$isPortalBook(CastSource source) {
        return source == CastSource.SPELLBOOK
                && TuningCatalog.NATIVE_PORTAL_ID.equals(((AbstractSpell) (Object) this).getSpellResource());
    }

    @WrapMethod(method = "attemptInitiateCast", remap = false)
    private boolean arcanum$captureOpening(ItemStack stack, int spellLevel, Level world, Player player,
                                           CastSource source, boolean cooldown, String slot, Operation<Boolean> original) {
        AbstractSpell spell = (AbstractSpell) (Object) this;
        if (!arcanum$isPortalBook(source) || world.isClientSide || !(player instanceof ServerPlayer serverPlayer))
            return original.call(stack, spellLevel, world, player, source, cooldown, slot);
        MagicData magic = MagicData.getPlayerMagicData(serverPlayer);
        if (magic.isCasting() || magic.getPlayerRecasts().hasRecastForSpell(spell.getSpellId()))
            return original.call(stack, spellLevel, world, player, source, cooldown, slot);
        TuningCastSnapshot snapshot;
        try { snapshot = TuningService.prepareCast(serverPlayer, TuningCatalog.NATIVE_PORTAL_ID, spellLevel, spell.getManaCost(spellLevel)); }
        catch (IllegalArgumentException | IllegalStateException unavailableBook) {
            // Native casting remains available if another mod supplies no compatible equipped grimoire.
            return original.call(stack, spellLevel, world, player, source, cooldown, slot);
        }
        boolean started = false;
        try {
            started = original.call(stack, spellLevel, world, player, source, cooldown, slot);
            return started;
        } finally { if (!started) TuningService.clearCast(serverPlayer, snapshot); }
    }

    @WrapMethod(method = "castSpell", remap = false)
    private void arcanum$finishOpening(Level world, int level, ServerPlayer player, CastSource source,
                                       boolean cooldown, Operation<Void> original) {
        TuningCastSnapshot snapshot = arcanum$isPortalBook(source) ? PortalCastBridge.prepared(player) : null;
        try { original.call(world, level, player, source, cooldown); }
        finally { if (snapshot != null) TuningService.clearCast(player, snapshot); }
    }

    @WrapOperation(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private void arcanum$openingEffect(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                       CastSource source, MagicData magic, Operation<Void> original) {
        TuningCastSnapshot snapshot = arcanum$isPortalBook(source) && caster instanceof ServerPlayer player
                ? PortalCastBridge.prepared(player) : null;
        if (snapshot != null && world == caster.level() && snapshot.level() == level
                && TuningService.validateAfterPayment((ServerPlayer) caster, snapshot)) {
            try (var ignored = PortalCastBridge.open(snapshot)) { original.call(spell, world, level, caster, source, magic); }
        } else original.call(spell, world, level, caster, source, magic);
    }

    @WrapMethod(method = "onServerCastComplete", remap = false)
    private void arcanum$cancelOpening(Level world, int level, LivingEntity caster, MagicData magic,
                                       boolean cancelled, Operation<Void> original) {
        TuningCastSnapshot snapshot = TuningCatalog.NATIVE_PORTAL_ID.equals(((AbstractSpell) (Object) this).getSpellResource())
                && caster instanceof ServerPlayer player ? PortalCastBridge.prepared(player) : null;
        try { original.call(world, level, caster, magic, cancelled); }
        finally { if (snapshot != null) TuningService.clearCast((ServerPlayer) caster, snapshot); }
    }
}
