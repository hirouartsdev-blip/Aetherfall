package dev.arcanum.visualbridge.visual;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ElementalCompositionTest {
    private final ElementalProjectileRule rule = new ElementalProjectileRule();
    private final ProjectileVisualContext normal = new ProjectileVisualContext(true, .75f, false);
    private static GlyphNode e(String name) { return new GlyphNode("ars_nouveau:glyph_" + name, GlyphNode.Kind.EFFECT); }
    private static GlyphNode m(String name) { return new GlyphNode("ars_nouveau:glyph_" + name, GlyphNode.Kind.MODIFIER); }
    private static SpellVisualDescriptor spell(GlyphNode... effects) {
        var recipe = new java.util.ArrayList<GlyphNode>();
        recipe.add(new GlyphNode(FireProjectileRule.PROJECTILE, GlyphNode.Kind.CAST_FORM));
        recipe.addAll(List.of(effects)); return SpellVisualDescriptor.parse(recipe);
    }
    @Test void eachSchoolSelectsItsRealSemanticFamily() {
        var glyphs = List.of("ignite", "freeze", "grow", "heal", "wither");
        var expected = List.of(ElementalStyle.FIRE, ElementalStyle.ICE, ElementalStyle.NATURE,
                ElementalStyle.HOLY, ElementalStyle.VOID | ElementalStyle.NECROMANCY);
        for (int n = 0; n < glyphs.size(); n++)
            assertEquals(expected.get(n), style(glyphs.get(n)));
    }
    @Test void extendedArsAndArcanumGlyphsSelectDistinctIronVisualFamilies() {
        assertEquals(ElementalStyle.WIND, style("gust"));
        assertEquals(ElementalStyle.WATER, style("conjure_water"));
        assertEquals(ElementalStyle.LIGHTNING, style("lightning"));
        assertEquals(ElementalStyle.EARTH, style("crush"));
        assertEquals(ElementalStyle.GRAVITY, style("gravity"));
        assertEquals(ElementalStyle.SUMMONING | ElementalStyle.NECROMANCY, style("summon_undead"));
        assertTrue(rule.resolve(spell(e("harm")), normal).isEmpty(), "neutral Harm keeps Ars's original renderer");
        assertEquals(ElementalStyle.FIRE, style("ignite", "harm"), "neutral Harm must not tint Fire arcane");
    }
    private int style(String... names) {
        var effects = java.util.Arrays.stream(names).map(ElementalCompositionTest::e).toArray(GlyphNode[]::new);
        String key = rule.resolve(spell(effects), normal).orElseThrow().visualKey();
        var action = SpellVisualKey.parse(key);
        return action == null ? ElementalStyle.fromKey(key).mask() : action.elements().mask();
    }
    @Test void elementalLayersAreIndependentOfRecipeOrderAndNeutralDamage() {
        var forward = rule.resolve(spell(e("ignite"), e("freeze"), e("harm")), normal).orElseThrow();
        var backward = rule.resolve(spell(e("freeze"), e("harm"), e("ignite")), normal).orElseThrow();
        assertEquals(forward.visualKey(), backward.visualKey());
        assertEquals(List.of(ElementalStyle.FIRE, ElementalStyle.ICE), ElementalStyle.fromKey(forward.visualKey()).layers());
    }
    @Test void pureIgniteRetainsItsEstablishedParametersExactly() {
        var recipe = spell(e("ignite"), m("aoe"), m("extend_time"), m("amplify"));
        assertEquals(new FireProjectileRule().resolve(recipe, normal), rule.resolve(recipe, normal));
    }
    @Test void registeredTemporalGlyphComposesWithoutInventingAnIronCast() {
        var time = new GlyphNode("arcanum_visual_bridge:glyph_temporal_stasis", GlyphNode.Kind.EFFECT);
        var profile = rule.resolve(spell(time, m("extend_time"), m("amplify")), normal).orElseThrow();
        assertEquals(ElementalStyle.TIME, ElementalStyle.fromKey(profile.visualKey()).mask());
        assertEquals(80, profile.durationTicks()); assertTrue(profile.intensity() > 1);
        var combined = rule.resolve(spell(time, e("freeze")), normal).orElseThrow();
        assertEquals(ElementalStyle.TIME | ElementalStyle.ICE, ElementalStyle.fromKey(combined.visualKey()).mask());
    }
    @Test void hurricaneOnlyAcceptsTheFireLayerThatHasServerMechanics() {
        var hurricane = new GlyphNode("arcanum_visual_bridge:glyph_hurricane", GlyphNode.Kind.EFFECT);
        var ignite = e("ignite");
        var freeze = e("freeze");
        var fire = rule.resolve(spell(hurricane, ignite), normal).orElseThrow();
        var cold = rule.resolve(spell(hurricane, freeze), normal).orElseThrow();
        assertEquals(ElementalStyle.WIND | ElementalStyle.FIRE, SpellVisualKey.parse(fire.visualKey()).elements().mask());
        assertEquals(ElementalStyle.WIND, SpellVisualKey.parse(cold.visualKey()).elements().mask());
    }
    @Test void exactActionRegistryKeepsItsSilhouetteWhenAnElementIsAdded() {
        var actions = new SpellActionRegistry();
        actions.register("addon:glyph_quake", SpellVisualKey.Action.CRUSH);
        var actionRule = new ElementalProjectileRule(actions);
        var profile = actionRule.resolve(spell(
                new GlyphNode("addon:glyph_quake", GlyphNode.Kind.EFFECT), e("ignite")), normal).orElseThrow();
        var key = SpellVisualKey.parse(profile.visualKey());
        assertNotNull(key);
        assertEquals(SpellVisualKey.Action.CRUSH, key.action());
        assertEquals(ElementalStyle.FIRE, key.elements().mask());
        assertNotEquals(VisualProfile.FIRE_PROJECTILE, profile.visualKey());
    }
    @Test void unknownAndConflictingActionsFailClosed() {
        assertTrue(rule.resolve(spell(e("ignite"),
                new GlyphNode("other:glyph_unknown", GlyphNode.Kind.EFFECT)), normal).isEmpty());
        var profile = rule.resolve(spell(
                new GlyphNode("arcanum_visual_bridge:glyph_hurricane", GlyphNode.Kind.EFFECT), e("crush")), normal);
        assertTrue(profile.isEmpty());
    }
    @Test void modifiersCannotLeakAcrossEffectsOrManufactureProjectiles() {
        var recipe = spell(e("harm"), m("amplify"), m("amplify"), m("aoe"), e("freeze"), m("split"));
        var profile = rule.resolve(recipe, normal).orElseThrow();
        assertEquals(1, profile.projectileCount()); assertEquals(0, profile.aoe()); assertEquals(1, profile.intensity());
        var amplified = rule.resolve(spell(e("freeze"), m("amplify")), normal).orElseThrow();
        assertTrue(amplified.intensity() > profile.intensity());
    }
    @Test void unknownArcanumAndSpecialEntitiesKeepTheirOriginalRenderer() {
        assertTrue(rule.resolve(spell(e("harm")), normal).isEmpty());
        assertTrue(rule.resolve(spell(new GlyphNode("other:glyph_freeze", GlyphNode.Kind.EFFECT)), normal).isEmpty());
        assertTrue(rule.resolve(spell(e("freeze")), new ProjectileVisualContext(false, .75f, true)).isEmpty());
    }
    @Test void boundsAreSharedAcrossCompositionsAndCannotGrowUnbounded() {
        var recipe = new java.util.ArrayList<GlyphNode>(); recipe.add(e("freeze"));
        for (int n = 0; n < 300; n++) recipe.add(m("amplify"));
        var profile = rule.resolve(spell(recipe.toArray(GlyphNode[]::new)), normal).orElseThrow();
        assertEquals(2.5f, profile.intensity()); assertEquals(.85f, profile.radius());
        for (int family : new int[]{ElementalStyle.FIRE, ElementalStyle.ICE, ElementalStyle.NATURE, ElementalStyle.HOLY,
                ElementalStyle.VOID, ElementalStyle.TIME, ElementalStyle.WIND, ElementalStyle.WATER,
                ElementalStyle.LIGHTNING, ElementalStyle.EARTH, ElementalStyle.GRAVITY, ElementalStyle.SUMMONING,
                ElementalStyle.NECROMANCY, ElementalStyle.ARCANE, ElementalStyle.BLOOD, ElementalStyle.POISON}) {
            var value = new ElementalStyle(family);
            assertEquals(value, ElementalStyle.fromKey(value.key()));
        }
        var all = new ElementalStyle(0xFFFF);
        assertEquals(all, ElementalStyle.fromKey(all.key()));
        assertThrows(IllegalArgumentException.class, () -> new ElementalStyle(0x10000));
        assertNull(ElementalStyle.fromKey("arcanum_visual_bridge:projectile_elements_65536"));
        assertNull(ElementalStyle.fromKey("other:projectile_elements_3"));
    }
}
