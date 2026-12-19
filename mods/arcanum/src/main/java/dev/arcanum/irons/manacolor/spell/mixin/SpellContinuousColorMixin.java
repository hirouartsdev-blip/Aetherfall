package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import java.util.Optional;

/** Captures native overridden continuous-cast and cast-complete callbacks at their real dispatcher. */
@Mixin(value = MagicManager.class, remap = false)
public abstract class SpellContinuousColorMixin {
    @WrapOperation(method = "lambda$tick$0", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private void arcanum$continuousColor(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                          MagicData magic, Operation<Void> original) {
        if (SpellEffectColors.isBloodSpell(spell.getSpellResource())) {
            try (var ignored = SpellManaColorContext.suppress()) { original.call(spell, world, level, caster, magic); }
            return;
        }
        var color = colorFor(spell, caster);
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(spell, world, level, caster, magic); }
        } else original.call(spell, world, level, caster, magic);
    }

    /** Heat Surge and other spells that release their effect when the long cast completes. */
    @WrapOperation(method = "lambda$tick$0", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onServerCastComplete(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;Z)V"), remap = false, require = 0)
    private void arcanum$completeColor(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                        MagicData magic, boolean cancelled, Operation<Void> original) {
        if (SpellEffectColors.isBloodSpell(spell.getSpellResource())) {
            try (var ignored = SpellManaColorContext.suppress()) { original.call(spell, world, level, caster, magic, cancelled); }
            return;
        }
        var color = colorFor(spell, caster);
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(spell, world, level, caster, magic, cancelled); }
        } else original.call(spell, world, level, caster, magic, cancelled);
    }

    private static Optional<ManaCastColor> colorFor(AbstractSpell spell, LivingEntity caster) {
        return caster instanceof ServerPlayer player ? SpellCastColors.forServerCast(player, spell.getSpellResource()) : Optional.empty();
    }
}
