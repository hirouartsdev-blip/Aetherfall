package dev.arcanum.irons.mixin.spellparticles;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.spell.buff.SpellLayerColors;
import io.redspace.ironsspellbooks.spells.fire.BurningDashSpell;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/** Emitted from ClientPlayerEvents.onPlayerTick for nearby casters, outside any cast callback. */
@Mixin(value = BurningDashSpell.class, remap = false)
public abstract class BurningDashAmbientColorMixin {
    @WrapMethod(method = "ambientParticles", remap = false)
    private static void arcanum$ambientColor(net.minecraft.client.multiplayer.ClientLevel level, LivingEntity entity, Operation<Void> original) {
        var color = SpellLayerColors.caster(entity);
        if (color.isEmpty()) { original.call(level, entity); return; }
        try (var ignored = SpellManaColorContext.push(color.get())) { original.call(level, entity); }
    }
}
