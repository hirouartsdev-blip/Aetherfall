package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Both native expiration and player recast dismissal retain the summon's initial particle snapshot. */
@Mixin(value = SummonManager.class, remap = false)
public abstract class SpellSummonDismissColorMixin {
    @WrapOperation(method = {"levelTick", "lambda$recastFinishedHelper$0"}, at = @At(value = "INVOKE", target =
            "Lio/redspace/ironsspellbooks/entity/mobs/IMagicSummon;onUnSummon()V"), remap = false)
    private static void arcanum$dismissParticles(IMagicSummon summon, Operation<Void> original) {
        var color = summon instanceof Entity entity ? SpellEffectColors.particleColorFor(entity)
                : java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty();
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(summon); }
        } else original.call(summon);
    }
}
