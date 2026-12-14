package dev.arcanum.visualbridge.sustained;

import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAOE;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDampen;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentFortune;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentRandomize;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import dev.arcanum.visualbridge.common.spell.EffectWindWard;
import net.minecraft.world.item.ItemStack;

/** Exact supported recipes; unrelated books retain their original Ars behavior. */
public final class SustainedRecipe {
    public enum Kind { WIND_WARD, HEAL }
    public record Selection(Kind kind, boolean self) { }

    public static boolean isSustainedBook(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof SpellBook)) return false;
        var caster = SpellCasterRegistry.from(stack);
        return caster != null && parse(caster.getSpell()) != null;
    }

    public static Selection parse(Spell spell) {
        if (spell == null) return null;
        var parts = spell.unsafeList();
        if (parts.size() < 2 || parts.size() > 32) return null;
        boolean self = parts.getFirst() == MethodSelf.INSTANCE;
        if (!self && parts.getFirst() != MethodTouch.INSTANCE) return null;
        Kind kind = parts.get(1) == EffectWindWard.INSTANCE ? Kind.WIND_WARD
                : parts.get(1) == EffectHeal.INSTANCE ? Kind.HEAL : null;
        if (kind == null) return null;
        for (int index = 2; index < parts.size(); index++) {
            var part = parts.get(index);
            boolean common = part == AugmentAmplify.INSTANCE || part == AugmentDampen.INSTANCE;
            boolean compatible = kind == Kind.WIND_WARD ? part == AugmentAOE.INSTANCE
                    : part == AugmentFortune.INSTANCE || part == AugmentRandomize.INSTANCE;
            if (!common && !compatible) return null;
        }
        return new Selection(kind, self);
    }
    private SustainedRecipe() { }
}
