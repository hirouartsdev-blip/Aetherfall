package dev.arcanum.visualbridge.visual;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads every effect and keeps each effect's own modifiers. It never changes the Ars recipe. */
public record SpellSemantics(Set<GlyphSemantics.Element> elements, String castForm,
                             List<Effect> effects, List<String> unknownGlyphs, boolean wellFormed) {
    public SpellSemantics { elements = Set.copyOf(elements); effects = List.copyOf(effects); unknownGlyphs = List.copyOf(unknownGlyphs); }
    public record Effect(String glyphId, GlyphSemantics.Metadata metadata, Map<String, Integer> modifiers) {
        public Effect { modifiers = Map.copyOf(modifiers); }
    }
    public boolean hybrid() { return elements.size() > 1; }
    public static SpellSemantics classify(SpellVisualDescriptor descriptor) {
        Set<GlyphSemantics.Element> elements = EnumSet.noneOf(GlyphSemantics.Element.class);
        List<Effect> effects = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (var owner : descriptor.effects()) {
            var metadata = GlyphSemantics.get(owner.id());
            if (metadata == null) unknown.add(owner.id());
            else elements.addAll(metadata.elements());
            Map<String, Integer> modifiers = new LinkedHashMap<>();
            for (String id : owner.modifiers()) modifiers.merge(id, 1, Integer::sum);
            effects.add(new Effect(owner.id(), metadata, modifiers));
        }
        if (elements.isEmpty() && unknown.isEmpty() && !descriptor.effects().isEmpty())
            elements.add(GlyphSemantics.Element.ARCANE);
        return new SpellSemantics(elements, descriptor.castForm().map(SpellVisualDescriptor.OwnedGlyph::id).orElse(""), effects, unknown, descriptor.wellFormed());
    }
}
