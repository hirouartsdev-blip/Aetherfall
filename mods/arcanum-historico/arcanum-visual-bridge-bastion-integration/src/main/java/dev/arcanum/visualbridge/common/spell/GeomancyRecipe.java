package dev.arcanum.visualbridge.common.spell;

import com.hollingsworth.arsnouveau.api.spell.*;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAccelerate;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDecelerate;
import com.hollingsworth.arsnouveau.common.spell.method.*;
import java.util.Optional;

/** Exact adjacent block, original indexes and owner-local augments; no global glyph-name scans. */
public final class GeomancyRecipe {
    public record Plan(int groundingIndex, int shapeIndex, int actionIndex, int endExclusive,
                       EffectGeomancy shape, EffectGeomancy action) { }
    public static boolean containsGeomancy(Spell spell) {
        if (spell == null) return false;
        for (var part : spell.recipe()) if (part instanceof EffectGeomancy) return true;
        return false;
    }
    public static Optional<Plan> compile(Spell spell) {
        if (spell == null || spell.size() < 4) return Optional.empty();
        var cast = spell.get(0);
        if (cast != MethodProjectile.INSTANCE && cast != MethodTouch.INSTANCE
                && cast != MethodSelf.INSTANCE && cast != MethodUnderfoot.INSTANCE) return Optional.empty();
        int i = 1;
        while (i < spell.size() && spell.get(i) instanceof AbstractAugment) {
            // Multiple projectiles or repeated hits would multiply the action. They are unsupported.
            if (spell.get(i) != AugmentAccelerate.INSTANCE && spell.get(i) != AugmentDecelerate.INSTANCE)
                return Optional.empty();
            i++;
        }
        int ground = i++;
        if (ground >= spell.size() || spell.get(ground) != EffectGeomancy.GROUNDING) return Optional.empty();
        int shapeIndex = i;
        if (i >= spell.size() || !(spell.get(i++) instanceof EffectGeomancy shape)
                || (shape != EffectGeomancy.FAULT && shape != EffectGeomancy.UPLIFT)) return Optional.empty();
        while (i < spell.size() && spell.get(i) instanceof AbstractAugment augment) {
            if (!shape.getCompatibleAugments().contains(augment)) return Optional.empty();
            i++;
        }
        int actionIndex = i;
        if (i >= spell.size() || !(spell.get(i++) instanceof EffectGeomancy action)) return Optional.empty();
        if (!((shape == EffectGeomancy.FAULT && action == EffectGeomancy.FRACTURE)
                || (shape == EffectGeomancy.UPLIFT && action == EffectGeomancy.STONE_SPIRES)
                || (shape == EffectGeomancy.UPLIFT && action == EffectGeomancy.BASTION))) return Optional.empty();
        // The defensive crescent has one fixed caster-relative anchor, never a projectile or a remote target.
        if (action == EffectGeomancy.BASTION && (cast != MethodUnderfoot.INSTANCE || ground != 1))
            return Optional.empty();
        while (i < spell.size() && spell.get(i) instanceof AbstractAugment augment) {
            if (!action.getCompatibleAugments().contains(augment)) return Optional.empty();
            i++;
        }
        // Infusion/continuation needs a separate contract. Reject tails instead of applying them many times.
        return i == spell.size() ? Optional.of(new Plan(ground, shapeIndex, actionIndex, i, shape, action)) : Optional.empty();
    }
    private GeomancyRecipe() { }
}
