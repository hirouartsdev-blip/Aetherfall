package dev.arcanum.irons.mixin.spellparticles;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ICastData;
import io.redspace.ironsspellbooks.player.ClientSpellCastHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Native packets explicitly identify their caster/recipient; use that author's server snapshot. */
@Mixin(value = ClientSpellCastHelper.class, remap = false)
public abstract class SpellClientCallbackColorMixin {
    @WrapOperation(method = "handleClientboundOnClientCast", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onClientCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/ICastData;)V"), remap = false)
    private static void arcanum$clientCast(AbstractSpell spell, Level world, int level, LivingEntity caster, ICastData data, Operation<Void> original) {
        var color = SpellManaColorContext.current().or(() -> SpellCastColors.forClientCast(caster.getUUID(), spell.getSpellResource()));
        if (color.isEmpty()) original.call(spell, world, level, caster, data);
        else try (var ignored = SpellManaColorContext.push(color.get())) { original.call(spell, world, level, caster, data); }
    }
    @WrapOperation(method = "handleClientBoundOnCastStarted", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onClientPreCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"), remap = false)
    private static void arcanum$clientPreparation(AbstractSpell spell, Level world, int level, LivingEntity caster,
                                                  InteractionHand hand, MagicData data, Operation<Void> original) {
        var color = SpellManaColorContext.current().or(() -> SpellCastColors.forClientCast(caster.getUUID(), spell.getSpellResource()));
        if (color.isEmpty()) original.call(spell, world, level, caster, hand, data);
        else try (var ignored = SpellManaColorContext.push(color.get())) { original.call(spell, world, level, caster, hand, data); }
    }
}
