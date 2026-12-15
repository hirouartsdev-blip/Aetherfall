package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import dev.arcanum.irons.manacolor.spell.SpellEffectColorNetwork;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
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

/** Wraps native effect callbacks only; original mana, damage, level, events and cast flow stay owned by Iron. */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class SpellManaColorCaptureMixin {
    @WrapMethod(method = "attemptInitiateCast", remap = false)
    private boolean arcanum$startColor(ItemStack stack, int level, Level world, Player player, CastSource source,
                                       boolean cooldown, String slot, Operation<Boolean> original) {
        var spell = (AbstractSpell) (Object) this;
        if (world.isClientSide || !(player instanceof ServerPlayer caster)) return original.call(stack, level, world, player, source, cooldown, slot);
        if (SpellEffectColors.isBloodSpell(spell.getSpellResource())) {
            try (var ignored = SpellManaColorContext.suppress()) { return original.call(stack, level, world, player, source, cooldown, slot); }
        }
        if (!SpellEffectColors.supports(spell.getSpellResource())
                || MagicData.getPlayerMagicData(caster).isCasting()) return original.call(stack, level, world, player, source, cooldown, slot);
        var color = SpellEffectColors.capture(caster);
        if (color.isEmpty()) return original.call(stack, level, world, player, source, cooldown, slot);
        try (var ignored = SpellManaColorContext.push(color.get())) {
            boolean started = original.call(stack, level, world, player, source, cooldown, slot);
            if (started) SpellCastColors.started(caster, spell.getSpellResource(), color.get());
            return started;
        }
    }
    @WrapOperation(method = "castSpell", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private void arcanum$castColor(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                    CastSource source, MagicData magic, Operation<Void> original) {
        if (SpellEffectColors.isBloodSpell(spell.getSpellResource())) {
            try (var ignored = SpellManaColorContext.suppress()) { original.call(spell, world, level, caster, source, magic); }
            return;
        }
        var color = caster instanceof ServerPlayer player ? SpellCastColors.forServerCast(player, spell.getSpellResource())
                : java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty();
        if (color.isPresent()) {
            SpellEffectColorNetwork.sendCast((ServerPlayer) caster, spell.getSpellResource(), color.get());
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(spell, world, level, caster, source, magic); }
        } else original.call(spell, world, level, caster, source, magic);
    }
    @WrapMethod(method = "onServerCastComplete", remap = false)
    private void arcanum$finishColor(Level world, int level, LivingEntity caster, MagicData magic,
                                      boolean cancelled, Operation<Void> original) {
        try { original.call(world, level, caster, magic, cancelled); }
        finally { if (caster instanceof ServerPlayer player) SpellCastColors.finished(player, ((AbstractSpell) (Object) this).getSpellResource()); }
    }
}
