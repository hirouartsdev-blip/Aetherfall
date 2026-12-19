package dev.arcanum.irons.manacolor.spell.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/** Delayed child entities/particles inherit the parent's cast snapshot, not a later profile color. */
@Mixin(ServerLevel.class)
public abstract class SpellEffectServerTickMixin {
    @WrapMethod(method = "tickNonPassenger")
    private void arcanum$tickEffectColor(Entity entity, Operation<Void> original) {
        if (entity instanceof dev.arcanum.irons.manacolor.ManaCastColorCarrier) { original.call(entity); return; }
        var color = SpellEffectColors.particleColorFor(entity);
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) { original.call(entity); }
        } else original.call(entity);
    }
}
