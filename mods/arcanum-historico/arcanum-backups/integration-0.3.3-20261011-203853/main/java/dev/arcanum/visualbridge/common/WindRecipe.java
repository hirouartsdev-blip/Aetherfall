package dev.arcanum.visualbridge.common;

import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAOE;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDampen;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentPierce;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectKnockback;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import net.minecraft.world.item.ItemStack;

/** The current channel is exactly Touch -> Gust, with modifiers owned by Gust. */
public final class WindRecipe {
    public static boolean isWindBook(ItemStack stack) {
        if (!(stack.getItem() instanceof SpellBook)) return false;
        var caster = SpellCasterRegistry.from(stack);
        return caster != null && isWindSpell(caster.getSpell());
    }

    public static boolean isWindSpell(Spell spell) {
        if (spell == null) return false;
        var parts = spell.unsafeList();
        if (parts.size() < 2 || parts.get(0) != MethodTouch.INSTANCE
                || parts.get(1) != EffectKnockback.INSTANCE) return false;
        for (int index = 2; index < parts.size(); index++) {
            var part = parts.get(index);
            if (part != AugmentAmplify.INSTANCE && part != AugmentDampen.INSTANCE
                    && part != AugmentAOE.INSTANCE && part != AugmentPierce.INSTANCE) return false;
        }
        return true;
    }
    private WindRecipe() {}
}
