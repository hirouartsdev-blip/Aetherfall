package dev.arcanum.visualbridge.visual;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class SpellSemanticsTest {
    private static GlyphNode effect(String id) { return new GlyphNode("ars_nouveau:glyph_" + id, GlyphNode.Kind.EFFECT); }
    private static SpellVisualDescriptor recipe(GlyphNode... effects) {
        var entries = new java.util.ArrayList<GlyphNode>();
        entries.add(new GlyphNode("ars_nouveau:glyph_projectile", GlyphNode.Kind.CAST_FORM));
        entries.addAll(List.of(effects)); return SpellVisualDescriptor.parse(entries);
    }
    @Test void compositionReadsAllEffectsInEitherOrder() {
        var a = SpellSemantics.classify(recipe(effect("ignite"), effect("freeze")));
        var b = SpellSemantics.classify(recipe(effect("freeze"), effect("ignite")));
        assertEquals(Set.of(GlyphSemantics.Element.FIRE, GlyphSemantics.Element.ICE), a.elements());
        assertEquals(a.elements(), b.elements()); assertTrue(a.hybrid());
    }
    @Test void neutralDamageDoesNotChangeFireClassification() {
        assertEquals(Set.of(GlyphSemantics.Element.FIRE), SpellSemantics.classify(recipe(effect("ignite"), effect("harm"))).elements());
    }
    @Test void knownNeutralOnlyGetsTheArcaneFallback() {
        assertEquals(Set.of(GlyphSemantics.Element.ARCANE), SpellSemantics.classify(recipe(effect("harm"))).elements());
    }
    @Test void modifiersStayWithTheirOwner() {
        var descriptor = recipe(effect("freeze"), new GlyphNode("ars_nouveau:glyph_amplify", GlyphNode.Kind.MODIFIER), effect("ignite"));
        var semantic = SpellSemantics.classify(descriptor);
        assertEquals(1, semantic.effects().getFirst().modifiers().get("ars_nouveau:glyph_amplify"));
        assertTrue(semantic.effects().getLast().modifiers().isEmpty());
        assertEquals(4, descriptor.recipe().size());
    }
    @Test void unknownAddonIsReportedRatherThanGuessedFromItsName() {
        var semantic = SpellSemantics.classify(recipe(new GlyphNode("other:glyph_fire_looking_name", GlyphNode.Kind.EFFECT)));
        assertEquals(Set.of(), semantic.elements());
        assertEquals(List.of("other:glyph_fire_looking_name"), semantic.unknownGlyphs());
    }
    @Test void extensibleMetadataCanExpressHybridSummoning() {
        var semantic = SpellSemantics.classify(recipe(effect("summon_undead")));
        assertEquals(Set.of(GlyphSemantics.Element.SUMMONING, GlyphSemantics.Element.NECROMANCY), semantic.elements());
        assertTrue(semantic.effects().getFirst().metadata().persistent());
    }
}
