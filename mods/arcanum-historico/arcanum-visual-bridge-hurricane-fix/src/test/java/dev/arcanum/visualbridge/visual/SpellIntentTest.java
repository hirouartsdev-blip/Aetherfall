package dev.arcanum.visualbridge.visual;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SpellIntentTest {
    private final ElementalProjectileRule rule = new ElementalProjectileRule();
    private final ProjectileVisualContext projectile = new ProjectileVisualContext(true, .75f, false);

    @Test void fireChangesAHurricanePaletteWithoutChangingItsShapeToFireball() {
        var profile = rule.resolve(recipe("arcanum_visual_bridge:glyph_hurricane", "ars_nouveau:glyph_ignite"), projectile).orElseThrow();
        var key = SpellVisualKey.parse(profile.visualKey());
        assertNotNull(key);
        assertEquals(SpellVisualKey.Action.HURRICANE, key.action());
        assertEquals(ElementalStyle.WIND | ElementalStyle.FIRE, key.elements().mask());
        assertNotEquals(VisualProfile.FIRE_PROJECTILE, profile.visualKey());
    }

    @Test void crushOwnsTheMainSilhouetteWhenCombinedWithFire() {
        var profile = rule.resolve(recipe("ars_nouveau:glyph_crush", "ars_nouveau:glyph_ignite"), projectile).orElseThrow();
        var key = SpellVisualKey.parse(profile.visualKey());
        assertNotNull(key);
        assertEquals(SpellVisualKey.Action.CRUSH, key.action());
        assertTrue(key.elements().has(ElementalStyle.FIRE));
        assertTrue(key.elements().has(ElementalStyle.EARTH));
    }

    @Test void unknownEffectsCannotFallThroughToTheFireballRenderer() {
        var spell = recipe("ars_nouveau:glyph_ignite", "another_addon:glyph_unknown_visual");
        assertTrue(rule.resolve(spell, projectile).isEmpty());
        assertTrue(new FireProjectileRule().resolve(spell, projectile).isEmpty());
    }

    @Test void aKnownActionKeepsItsShapeWhenAnotherAddonHasNoVisualAdapterYet() {
        var spell = recipe("arcanum_visual_bridge:glyph_hurricane", "ars_nouveau:glyph_ignite",
                "another_addon:glyph_unknown_visual");
        var profile = rule.resolve(spell, projectile).orElseThrow();
        assertEquals(SpellVisualKey.Action.HURRICANE, SpellVisualKey.parse(profile.visualKey()).action());
        assertEquals(ElementalStyle.WIND | ElementalStyle.FIRE,
                SpellVisualKey.parse(profile.visualKey()).elements().mask());
    }

    @Test void aPureIgniteWithNeutralHarmRemainsAFireball() {
        var profile = rule.resolve(recipe("ars_nouveau:glyph_ignite", "ars_nouveau:glyph_harm"), projectile).orElseThrow();
        assertEquals(VisualProfile.FIRE_PROJECTILE, profile.visualKey());
    }

    @Test void actionKeysRejectUnknownActionsAndInvalidPalettes() {
        assertNull(SpellVisualKey.parse("arcanum_visual_bridge:spell_meteor_1"));
        assertNull(SpellVisualKey.parse("arcanum_visual_bridge:spell_crush_0"));
        assertTrue(SpellVisualKey.supported("arcanum_visual_bridge:spell_hurricane_65"));
    }

    private static SpellVisualDescriptor recipe(String... effects) {
        var nodes = new java.util.ArrayList<GlyphNode>();
        nodes.add(new GlyphNode(FireProjectileRule.PROJECTILE, GlyphNode.Kind.CAST_FORM));
        for (String effect : effects) nodes.add(new GlyphNode(effect, GlyphNode.Kind.EFFECT));
        return SpellVisualDescriptor.parse(nodes);
    }
}
