package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ICastDataSerializable;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Wall of Fire, Thunder Step, Portal and similar spells build their real effect when the recast
 * window closes, outside any cast callback. Run that native callback inside the caster's color.
 */
@Mixin(value = PlayerRecasts.class, remap = false)
public abstract class SpellRecastFinishColorMixin {
    @WrapOperation(method = "triggerRecastComplete", at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onRecastFinished(Lnet/minecraft/server/level/ServerPlayer;Lio/redspace/ironsspellbooks/capabilities/magic/RecastInstance;Lio/redspace/ironsspellbooks/capabilities/magic/RecastResult;Lio/redspace/ironsspellbooks/api/spells/ICastDataSerializable;)V"), remap = false)
    private void arcanum$recastFinishColor(AbstractSpell spell, ServerPlayer player, RecastInstance recast, RecastResult result,
                                            ICastDataSerializable data, Operation<Void> original) {
        if (player == null || player.level().isClientSide) { original.call(spell, player, recast, result, data); return; }
        if (SpellEffectColors.isBloodSpell(spell.getSpellResource())) {
            try (var ignored = SpellManaColorContext.suppress()) { original.call(spell, player, recast, result, data); }
            return;
        }
        var color = SpellEffectColors.supports(spell.getSpellResource()) ? SpellEffectColors.capture(player)
                : java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty();
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(spell, player, recast, result, data); }
        } else original.call(spell, player, recast, result, data);
    }
}
