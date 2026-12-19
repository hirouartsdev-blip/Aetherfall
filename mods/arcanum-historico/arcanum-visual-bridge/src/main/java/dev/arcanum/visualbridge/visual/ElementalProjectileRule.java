package dev.arcanum.visualbridge.visual;

import java.util.Optional;

/** Composes per-glyph metadata instead of enumerating recipes. */
public final class ElementalProjectileRule implements VisualRule {
    private final FireProjectileRule fire = new FireProjectileRule();
    private final SpellActionRegistry actions;

    public ElementalProjectileRule() {
        this(SpellActionRegistry.defaults());
    }

    public ElementalProjectileRule(SpellActionRegistry actions) {
        this.actions = java.util.Objects.requireNonNull(actions, "actions");
    }

    @Override public String id() { return "arcanum_visual_bridge:elemental_projectile"; }
    @Override public int priority() { return 20; }
    @Override public Optional<VisualProfile> resolve(SpellVisualDescriptor spell, ProjectileVisualContext context) {
        if (!context.normalProjectile() || !spell.wellFormed() || spell.castForm().isEmpty()
                || !FireProjectileRule.PROJECTILE.equals(spell.castForm().get().id())) return Optional.empty();
        var semantics = SpellSemantics.classify(spell);
        // A recognized action owns the silhouette even if a second addon's
        // glyph has no presentation metadata yet. Unknown effects contribute
        // no invented art; they never turn a known hurricane/crush into fire.
        if (actions.ambiguous(spell)) return Optional.empty();
        var action = actions.resolve(spell).orElse(null);
        if (action == null && !semantics.unknownGlyphs().isEmpty()) return Optional.empty();
        var style = ElementalStyle.fromElements(semantics.elements());
        if (action == null && !spell.effects().isEmpty() && spell.effects().stream()
                .allMatch(effect -> {
                    var metadata = GlyphSemantics.get(effect.id());
                    return metadata != null && metadata.elements().isEmpty();
                })) return Optional.empty();
        if (action == SpellVisualKey.Action.HURRICANE) {
            // The field's implemented composition is wind plus the actual Ars Ignite effect.
            // Other effects still resolve through Ars, but do not recolor the vortex by guess.
            boolean ignite = spell.effects().stream().anyMatch(effect ->
                    FireProjectileRule.IGNITE.equals(effect.id()));
            style = new ElementalStyle(ElementalStyle.WIND | (ignite ? ElementalStyle.FIRE : 0));
        }
        // Pure known-neutral Ars effects get an arcane treatment. Unknown addon
        // glyphs still fall back to Ars' renderer rather than being guessed.
        if (style == null && !spell.effects().isEmpty() && spell.effects().stream()
                .allMatch(effect -> {
                    var metadata = GlyphSemantics.get(effect.id());
                    return metadata != null && metadata.elements().isEmpty();
                })) style = new ElementalStyle(ElementalStyle.ARCANE);
        if (style == null) return Optional.empty();
        // Effects that define a strong action own the silhouette. Elements from
        // the other effects only recolor/layer that action (Fire + Hurricane is
        // one flame-wrapped vortex; Crush + Fire remains an overhead impact).
        String selectedKey = action == null ? style.key() : new SpellVisualKey(action, style).encode();
        // Retain the exact established Ignite presentation parameters. A pure
        // Fire palette without the Ignite action has no visual association yet.
        var previous = fire.resolve(spell, context);
        if (action == null && style.mask() == ElementalStyle.FIRE) return previous;
        int aoe = 0, duration = 0, power = 0, repetitions = 0;
        for (var effect : spell.effects()) {
            var metadata = GlyphSemantics.get(effect.id());
            if (metadata == null || ElementalStyle.fromElements(metadata.elements()) == null) continue;
            repetitions++;
            aoe = Math.max(aoe, effect.count(FireProjectileRule.AOE));
            power = Math.max(power, effect.count("ars_nouveau:glyph_amplify")
                    - effect.count("ars_nouveau:glyph_dampen"));
            if (metadata.elements().contains(GlyphSemantics.Element.ICE)
                    || metadata.elements().contains(GlyphSemantics.Element.VOID)) {
                duration = Math.max(duration, Math.max(0, 200 + 100 * (effect.count(FireProjectileRule.EXTEND_TIME)
                        - effect.count(FireProjectileRule.DURATION_DOWN))));
            }
            if (metadata.elements().contains(GlyphSemantics.Element.TIME)) {
                duration = Math.max(duration, Math.clamp(60 + 20 * (effect.count(FireProjectileRule.EXTEND_TIME)
                        - effect.count(FireProjectileRule.DURATION_DOWN)), 20, 120));
            }
            if (metadata.persistent() && !metadata.elements().contains(GlyphSemantics.Element.TIME)) {
                duration = Math.max(duration, Math.clamp(120 + 20 * (effect.count(FireProjectileRule.EXTEND_TIME)
                        - effect.count(FireProjectileRule.DURATION_DOWN)), 20, 240));
            }
        }
        float intensity = Math.min(2.5f, Math.max(0.65f, 1 + .18f * power + .15f * aoe + .08f * Math.max(0, repetitions - 1)));
        float radius = Math.min(.85f, Math.max(.35f, .55f + .08f * aoe + .04f * power));
        if (previous.isPresent()) {
            intensity = Math.max(intensity, previous.get().intensity());
            radius = Math.max(radius, previous.get().radius());
            duration = Math.max(duration, previous.get().durationTicks());
        }
        var form = spell.castForm().get();
        return Optional.of(new VisualProfile(intensity, 1 + form.count(FireProjectileRule.SPLIT), duration,
                radius, context.speed(), form.count(FireProjectileRule.PIERCE), context.homing(), aoe, selectedKey));
    }
}
