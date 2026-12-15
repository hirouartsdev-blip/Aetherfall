package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Captures native overridden continuous-cast callbacks at their real dispatcher. */
@Mixin(value = MagicManager.class, remap = false)
public abstract class SpellContinuousColorMixin {
    @WrapOperation(method = "lambda$tick$0", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onServerCastTick(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private void arcanum$continuousColor(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                          MagicData magic, Operation<Void> original) {
        var color = caster instanceof ServerPlayer player ? SpellCastColors.forServerCast(player, spell.getSpellResource())
                : java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty();
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(spell, world, level, caster, magic); }
        } else original.call(spell, world, level, caster, magic);
    }
}
