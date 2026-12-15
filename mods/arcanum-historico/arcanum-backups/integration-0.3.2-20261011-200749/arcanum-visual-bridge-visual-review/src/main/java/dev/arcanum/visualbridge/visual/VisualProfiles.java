package dev.arcanum.visualbridge.visual;

import com.hollingsworth.arsnouveau.api.spell.AbstractAugment;
import com.hollingsworth.arsnouveau.api.spell.AbstractCastMethod;
import com.hollingsworth.arsnouveau.api.spell.AbstractEffect;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.entity.EntityHomingProjectileSpell;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.setup.registry.ModEntities;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Ars boundary: read the synchronized recipe, never the dehydrated client's caster or stats. */
public final class VisualProfiles {
    private static final VisualRuleRegistry RULES = new VisualRuleRegistry();
    // Spell.hashCode() inspects/mutates particle timelines; use weak identity to read only its recipe.
    private static final WeakIdentityCache<Spell, SpellVisualDescriptor> DESCRIPTORS = new WeakIdentityCache<>();

    static {
        RULES.register(new ElementalProjectileRule());
        RULES.register(new FireProjectileRule());
    }

    private VisualProfiles() {
    }

    public static VisualRuleRegistry rules() {
        return RULES;
    }

    /** Exact-ID association point for addon-provided Ars action glyphs. */
    public static SpellActionRegistry actionRegistry() {
        return SpellActionRegistry.defaults();
    }

    public static Optional<VisualProfile> forProjectile(EntityProjectileSpell projectile) {
        if (projectile == null) {
            return Optional.empty();
        }
        // getType() alone is unsafe: Ars subclasses can report the standard projectile type.
        boolean normal = projectile.getClass() == EntityProjectileSpell.class
                && projectile.getType() == ModEntities.SPELL_PROJ.get();
        SpellResolver resolver = projectile.resolver();
        if (resolver == null || resolver.spell == null || resolver.spell.isEmpty()) {
            // Spawn metadata may not have arrived yet. Never cache this temporary fallback.
            return Optional.empty();
        }
        float speed = (float) projectile.getDeltaMovement().length();
        boolean homing = projectile instanceof EntityHomingProjectileSpell
                || projectile.getType() == ModEntities.SPELL_PROJ_HOM.get();
        SpellVisualDescriptor descriptor = describe(resolver.spell);
        var context = new ProjectileVisualContext(normal, speed, homing);
        Optional<VisualProfile> profile = RULES.resolve(descriptor, context);
        if (profile.isPresent() || normal) return profile;

        // Ars uses dedicated arc/homing entity types whose renderers otherwise
        // draw their original particle orb. Reuse only the well-known action
        // mapping for those types; generic elemental recipes still fall back.
        boolean action = SpellActionRegistry.defaults().resolve(descriptor).isPresent();
        return action ? RULES.resolve(descriptor, new ProjectileVisualContext(true, speed, homing))
                : Optional.empty();
    }

    public static SpellVisualDescriptor describe(Spell spell) {
        return DESCRIPTORS.computeIfAbsent(spell, VisualProfiles::parseRecipe);
    }

    private static SpellVisualDescriptor parseRecipe(Spell spell) {
        List<GlyphNode> nodes = new ArrayList<>();
        for (AbstractSpellPart part : spell.recipe()) {
            GlyphNode.Kind kind = part instanceof AbstractAugment ? GlyphNode.Kind.MODIFIER
                    : part instanceof AbstractCastMethod ? GlyphNode.Kind.CAST_FORM
                    : part instanceof AbstractEffect ? GlyphNode.Kind.EFFECT
                    : GlyphNode.Kind.UNKNOWN;
            nodes.add(new GlyphNode(part.getRegistryName().toString(), kind));
        }
        return SpellVisualDescriptor.parse(nodes);
    }
}
