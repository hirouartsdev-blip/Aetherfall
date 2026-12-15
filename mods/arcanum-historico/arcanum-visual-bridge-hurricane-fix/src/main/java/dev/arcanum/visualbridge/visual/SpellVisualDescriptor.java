package dev.arcanum.visualbridge.visual;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The complete ordered recipe, with consecutive modifiers attached to their owning glyph.
 * It deliberately does not calculate spell stats or invoke any gameplay API.
 */
public record SpellVisualDescriptor(List<GlyphNode> recipe, Optional<OwnedGlyph> castForm,
                                    List<OwnedGlyph> effects, boolean wellFormed) {
    public SpellVisualDescriptor {
        recipe = List.copyOf(recipe);
        castForm = Objects.requireNonNull(castForm, "castForm");
        effects = List.copyOf(effects);
    }

    public static SpellVisualDescriptor parse(List<GlyphNode> recipe) {
        List<GlyphNode> entries = List.copyOf(recipe);
        List<OwnedGlyph> owners = new ArrayList<>();
        boolean valid = !entries.isEmpty() && entries.getFirst().kind() == GlyphNode.Kind.CAST_FORM;
        int castForms = 0;
        for (int index = 0; index < entries.size(); index++) {
            GlyphNode entry = entries.get(index);
            if (entry.kind() == GlyphNode.Kind.MODIFIER) {
                // A modifier without a preceding owner cannot be interpreted safely.
                valid = false;
                continue;
            }
            if (entry.kind() == GlyphNode.Kind.CAST_FORM) {
                castForms++;
                valid &= index == 0;
            } else if (entry.kind() == GlyphNode.Kind.UNKNOWN) {
                valid = false;
            }
            List<String> modifiers = new ArrayList<>();
            while (index + 1 < entries.size() && entries.get(index + 1).kind() == GlyphNode.Kind.MODIFIER) {
                modifiers.add(entries.get(++index).id());
            }
            owners.add(new OwnedGlyph(entry.id(), entry.kind(), modifiers));
        }
        Optional<OwnedGlyph> cast = owners.stream()
                .filter(owner -> owner.kind() == GlyphNode.Kind.CAST_FORM).findFirst();
        List<OwnedGlyph> effects = owners.stream()
                .filter(owner -> owner.kind() == GlyphNode.Kind.EFFECT).toList();
        return new SpellVisualDescriptor(entries, cast, effects, valid && castForms == 1);
    }

    public record OwnedGlyph(String id, GlyphNode.Kind kind, List<String> modifiers) {
        public OwnedGlyph {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(kind, "kind");
            modifiers = List.copyOf(modifiers);
        }

        public int count(String modifierId) {
            return (int) modifiers.stream().filter(modifierId::equals).count();
        }
    }
}
