package dev.arcanum.visualbridge.visual;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class SpellVisualRulesTest {
    private final FireProjectileRule rule = new FireProjectileRule();
    private final ProjectileVisualContext standard = new ProjectileVisualContext(true, 0.75f, false);

    @Test
    void projectileIgniteProducesTheBaselineVisualWithoutMinecraftRegistries() {
        VisualProfile profile = resolve(form(FireProjectileRule.PROJECTILE), effect(FireProjectileRule.IGNITE));
        assertAll(
                () -> assertEquals(1.0f, profile.intensity()),
                () -> assertEquals(1, profile.projectileCount()),
                () -> assertEquals(60, profile.durationTicks()),
                () -> assertEquals(0.55f, profile.radius()),
                () -> assertEquals(0.75f, profile.speed()),
                () -> assertFalse(profile.homing()),
                () -> assertEquals(VisualProfile.FIRE_PROJECTILE, profile.visualKey())
        );
    }

    @Test
    void modifiersStayWithTheirOwnerAcrossMultipleEffects() {
        SpellVisualDescriptor spell = parse(
                form(FireProjectileRule.PROJECTILE), modifier(FireProjectileRule.SPLIT),
                effect("ars_nouveau:glyph_harm"), modifier(FireProjectileRule.AOE),
                modifier(FireProjectileRule.EXTEND_TIME),
                effect(FireProjectileRule.IGNITE), modifier(FireProjectileRule.DURATION_DOWN));
        VisualProfile profile = rule.resolve(spell, standard).orElseThrow();
        assertAll(
                () -> assertEquals(2, profile.projectileCount()),
                () -> assertEquals(20, profile.durationTicks()),
                () -> assertEquals(0, profile.aoe()),
                () -> assertEquals(1.0f, profile.intensity()),
                () -> assertEquals(List.of(FireProjectileRule.AOE, FireProjectileRule.EXTEND_TIME),
                        spell.effects().getFirst().modifiers()),
                () -> assertEquals(List.of(FireProjectileRule.DURATION_DOWN),
                        spell.effects().get(1).modifiers())
        );
    }

    @Test
    void splitAndPierceAffectTheProjectileOnlyWhenOwnedByTheCastForm() {
        VisualProfile profile = resolve(
                form(FireProjectileRule.PROJECTILE), modifier(FireProjectileRule.SPLIT),
                modifier(FireProjectileRule.SPLIT), modifier(FireProjectileRule.PIERCE),
                effect(FireProjectileRule.IGNITE), modifier(FireProjectileRule.SPLIT),
                modifier(FireProjectileRule.PIERCE));
        assertEquals(3, profile.projectileCount());
        assertEquals(1, profile.pierce());
    }

    @Test
    void igniteDurationIsAnEffectEstimateIndependentFromProjectileFlight() {
        VisualProfile extended = resolve(
                form(FireProjectileRule.PROJECTILE), modifier(FireProjectileRule.EXTEND_TIME),
                effect(FireProjectileRule.IGNITE), modifier(FireProjectileRule.EXTEND_TIME),
                modifier(FireProjectileRule.EXTEND_TIME), modifier(FireProjectileRule.DURATION_DOWN));
        assertEquals(100, extended.durationTicks());
        assertEquals(0.75f, extended.speed());
        VisualProfile reduced = resolve(form(FireProjectileRule.PROJECTILE), effect(FireProjectileRule.IGNITE),
                modifier(FireProjectileRule.DURATION_DOWN), modifier(FireProjectileRule.DURATION_DOWN));
        assertEquals(0, reduced.durationTicks());
    }

    @Test
    void invalidAmplifyAndDampenDoNotInventIgnitePower() {
        VisualProfile profile = resolve(form(FireProjectileRule.PROJECTILE), effect(FireProjectileRule.IGNITE),
                modifier("ars_nouveau:glyph_amplify"), modifier("ars_nouveau:glyph_amplify"),
                modifier("ars_nouveau:glyph_dampen"));
        assertEquals(1.0f, profile.intensity());
        assertEquals(0.55f, profile.radius());
    }

    @Test
    void repeatedIgniteAndItsAoeIncreaseVisualBulkWithinTheConfiguredBound() {
        SpellVisualDescriptor recipe = parse(form(FireProjectileRule.PROJECTILE),
                effect(FireProjectileRule.IGNITE), modifier(FireProjectileRule.AOE),
                modifier(FireProjectileRule.EXTEND_TIME),
                effect("ars_nouveau:glyph_freeze"), modifier(FireProjectileRule.AOE),
                modifier(FireProjectileRule.AOE), modifier(FireProjectileRule.AOE),
                effect(FireProjectileRule.IGNITE), modifier(FireProjectileRule.AOE),
                modifier(FireProjectileRule.AOE), modifier(FireProjectileRule.AOE));
        VisualProfile profile = new ElementalProjectileRule().resolve(recipe, standard).orElseThrow();
        assertAll(
                () -> assertTrue(profile.intensity() > 1.0f),
                () -> assertEquals(3, profile.aoe()),
                () -> assertEquals(0.79f, profile.radius(), 0.001f),
                () -> assertEquals(200, profile.durationTicks()),
                () -> assertEquals("arcanum_visual_bridge:projectile_elements_3", profile.visualKey(),
                        "Fire + Ice keeps one composed silhouette, never the fireball fallback")
        );
    }

    @Test
    void suffixMatchesOtherNamespacesAndNonFireRecipesRemainUnchanged() {
        assertTrue(rule.resolve(parse(form("other:glyph_projectile"), effect(FireProjectileRule.IGNITE)), standard).isEmpty());
        assertTrue(rule.resolve(parse(form(FireProjectileRule.PROJECTILE), effect("other:glyph_ignite")), standard).isEmpty());
        assertTrue(rule.resolve(parse(form(FireProjectileRule.PROJECTILE), effect("ars_nouveau:glyph_harm")), standard).isEmpty());
        assertTrue(rule.resolve(parse(form("ars_nouveau:glyph_touch"), effect(FireProjectileRule.IGNITE)), standard).isEmpty());
    }

    @Test
    void malformedAndUnknownRecipesFailClosed() {
        assertTrue(rule.resolve(parse(), standard).isEmpty());
        assertTrue(rule.resolve(parse(modifier(FireProjectileRule.SPLIT), effect(FireProjectileRule.IGNITE)), standard).isEmpty());
        assertTrue(rule.resolve(parse(form(FireProjectileRule.PROJECTILE),
                form("ars_nouveau:glyph_touch"), effect(FireProjectileRule.IGNITE)), standard).isEmpty());
        assertTrue(rule.resolve(parse(form(FireProjectileRule.PROJECTILE),
                new GlyphNode("custom:unclassified_control", GlyphNode.Kind.UNKNOWN),
                effect(FireProjectileRule.IGNITE)), standard).isEmpty());
    }

    @Test
    void nestedOrSpecialProjectilesAreNotClaimedByTheFirstRule() {
        SpellVisualDescriptor spell = parse(form(FireProjectileRule.PROJECTILE), effect(FireProjectileRule.IGNITE));
        assertTrue(rule.resolve(spell, new ProjectileVisualContext(false, 0.75f, true)).isEmpty());
        assertEquals(1.5f, rule.resolve(spell, new ProjectileVisualContext(true, 1.5f, false)).orElseThrow().speed());
    }

    @Test
    void unavailableMovementUsesAFiniteBaselineForSpawnFrames() {
        assertEquals(0.75f, new ProjectileVisualContext(true, 0, false).speed());
        assertEquals(0.75f, new ProjectileVisualContext(true, Float.NaN, false).speed());
        assertEquals(0.75f, new ProjectileVisualContext(true, Float.POSITIVE_INFINITY, false).speed());
    }

    @Test
    void futureSpecificRulesCanOverrideDefaultsWithoutEditingTheParser() {
        VisualRuleRegistry registry = new VisualRuleRegistry();
        registry.register(rule);
        VisualProfile custom = new VisualProfile(2, 1, 60, 0.8f, 0.75f, 0, false, 1);
        VisualRule specific = new VisualRule() {
            public String id() { return "custom:projectile_fire_freeze"; }
            public int priority() { return 10; }
            public Optional<VisualProfile> resolve(SpellVisualDescriptor spell, ProjectileVisualContext context) {
                return spell.effects().stream().anyMatch(effect -> effect.id().equals("ars_nouveau:glyph_freeze"))
                        ? Optional.of(custom) : Optional.empty();
            }
        };
        registry.register(specific);
        assertEquals(custom, registry.resolve(parse(form(FireProjectileRule.PROJECTILE),
                effect(FireProjectileRule.IGNITE), effect("ars_nouveau:glyph_freeze")), standard).orElseThrow());
        assertThrows(IllegalArgumentException.class, () -> registry.register(specific));
    }

    @Test
    void descriptorSnapshotsCannotChangeWhenInputListsAreEdited() {
        java.util.ArrayList<GlyphNode> entries = new java.util.ArrayList<>(List.of(
                form(FireProjectileRule.PROJECTILE), effect(FireProjectileRule.IGNITE)));
        SpellVisualDescriptor descriptor = SpellVisualDescriptor.parse(entries);
        entries.clear();
        assertTrue(rule.resolve(descriptor, standard).isPresent());
        assertThrows(UnsupportedOperationException.class, () -> descriptor.recipe().clear());
        assertThrows(IllegalArgumentException.class, () -> effect("glyph_ignite"));
    }

    @Test
    void futureRulesCarryTheirOwnVisualKeyWithoutAccidentallyRequestingFire() {
        VisualProfile frost = new VisualProfile(1, 1, 60, 0.55f, 0.75f, 0, false, 0,
                "arcanum_visual_bridge:projectile_frost");
        VisualRuleRegistry registry = new VisualRuleRegistry();
        registry.register(new VisualRule() {
            public String id() { return "custom:frost"; }
            public Optional<VisualProfile> resolve(SpellVisualDescriptor spell, ProjectileVisualContext context) {
                return Optional.of(frost);
            }
        });
        VisualProfile selected = registry.resolve(parse(form(FireProjectileRule.PROJECTILE),
                effect("ars_nouveau:glyph_freeze")), standard).orElseThrow();
        assertEquals("arcanum_visual_bridge:projectile_frost", selected.visualKey());
        assertNotEquals(VisualProfile.FIRE_PROJECTILE, selected.visualKey());
        assertThrows(IllegalArgumentException.class, () -> new VisualProfile(
                1, 1, 60, 0.55f, 0.75f, 0, false, 0, "fire"));
    }

    @Test
    void weakDescriptorCacheNeverCallsMutableSpellHashOrEquality() {
        class MutableKey {
            @Override public int hashCode() { throw new AssertionError("must not inspect timelines"); }
            @Override public boolean equals(Object other) { throw new AssertionError("must use identity"); }
        }
        WeakIdentityCache<MutableKey, String> cache = new WeakIdentityCache<>();
        MutableKey first = new MutableKey();
        MutableKey second = new MutableKey();
        assertEquals("first recipe", cache.computeIfAbsent(first, ignored -> "first recipe"));
        assertEquals("first recipe", cache.computeIfAbsent(first, ignored -> {
            fail("same immutable recipe should only be parsed once");
            return "unreachable";
        }));
        assertEquals("different recipe", cache.computeIfAbsent(second, ignored -> "different recipe"));
    }

    private VisualProfile resolve(GlyphNode... nodes) {
        return rule.resolve(parse(nodes), standard).orElseThrow();
    }

    private static SpellVisualDescriptor parse(GlyphNode... nodes) {
        return SpellVisualDescriptor.parse(List.of(nodes));
    }

    private static GlyphNode form(String id) {
        return new GlyphNode(id, GlyphNode.Kind.CAST_FORM);
    }

    private static GlyphNode effect(String id) {
        return new GlyphNode(id, GlyphNode.Kind.EFFECT);
    }

    private static GlyphNode modifier(String id) {
        return new GlyphNode(id, GlyphNode.Kind.MODIFIER);
    }
}
