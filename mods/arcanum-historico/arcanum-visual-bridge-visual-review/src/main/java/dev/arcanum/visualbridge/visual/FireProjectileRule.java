package dev.arcanum.visualbridge.visual;

import java.util.List;
import java.util.Optional;

/** Conservative first mapping: ordinary Ars Projectile with one or more Ignite effects. */
public final class FireProjectileRule implements VisualRule {
    public static final String PROJECTILE = "ars_nouveau:glyph_projectile";
    public static final String IGNITE = "ars_nouveau:glyph_ignite";
    public static final String SPLIT = "ars_nouveau:glyph_split";
    public static final String PIERCE = "ars_nouveau:glyph_pierce";
    public static final String AOE = "ars_nouveau:glyph_aoe";
    public static final String EXTEND_TIME = "ars_nouveau:glyph_extend_time";
    public static final String DURATION_DOWN = "ars_nouveau:glyph_duration_down";

    @Override
    public String id() {
        return "arcanum_visual_bridge:projectile_fire";
    }

    @Override
    public Optional<VisualProfile> resolve(SpellVisualDescriptor spell, ProjectileVisualContext context) {
        if (!context.normalProjectile() || !spell.wellFormed()
                || spell.castForm().isEmpty() || !PROJECTILE.equals(spell.castForm().get().id())) {
            return Optional.empty();
        }
        List<SpellVisualDescriptor.OwnedGlyph> fire = spell.effects().stream()
                .filter(effect -> IGNITE.equals(effect.id())).toList();
        if (fire.isEmpty()) {
            return Optional.empty();
        }
        // A fireball is only the right silhouette when every other effect is
        // neutral. Action glyphs such as Crush and Hurricane select their own
        // geometry in ElementalProjectileRule; unknown addons fail closed.
        if (spell.effects().stream().anyMatch(effect -> !IGNITE.equals(effect.id())
                && (GlyphSemantics.get(effect.id()) == null
                || !GlyphSemantics.get(effect.id()).elements().isEmpty()))) return Optional.empty();

        SpellVisualDescriptor.OwnedGlyph form = spell.castForm().get();
        int aoe = fire.stream().mapToInt(effect -> effect.count(AOE)).max().orElse(0);
        int durationTicks = fire.stream().mapToInt(effect -> Math.max(0,
                60 + 40 * (effect.count(EXTEND_TIME) - effect.count(DURATION_DOWN)))).max().orElse(60);
        // Ignite does not accept Amplify/Dampen. Only its own AOE and repetitions affect visual bulk.
        float intensity = Math.min(2.5f, 1.0f + 0.2f * aoe + 0.18f * (fire.size() - 1));
        float radius = Math.min(0.85f, 0.55f + 0.12f * aoe + 0.06f * (fire.size() - 1));
        return Optional.of(new VisualProfile(intensity, 1 + form.count(SPLIT), durationTicks,
                radius, context.speed(), form.count(PIERCE), context.homing(), aoe));
    }
}
