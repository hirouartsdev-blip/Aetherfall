package dev.arcanum.irons.mixin.spellparticles;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellLayerColors;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.spells.fire.RaiseHellSpell;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/** Emitted from ClientPlayerEvents.onPlayerTick for nearby casters, outside any cast callback. */
@Mixin(value = RaiseHellSpell.class, remap = false)
public abstract class RaiseHellAmbientColorMixin {
    @WrapMethod(method = "ambientParticles", remap = false)
    private static void arcanum$ambientColor(LivingEntity entity, SyncedSpellData data, Operation<Void> original) {
        var color = SpellLayerColors.casting(entity, data.getCastingSpellId());
        if (color.isEmpty()) { original.call(entity, data); return; }
        try (var ignored = SpellManaColorContext.push(color.get())) { original.call(entity, data); }
    }
}
