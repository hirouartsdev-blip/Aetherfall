package dev.arcanum.visualbridge.visual;

import java.util.Objects;
import java.util.regex.Pattern;

/** An immutable, Minecraft-independent description of one recipe entry. */
public record GlyphNode(String id, Kind kind) {
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");

    public GlyphNode {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Glyph IDs must be namespaced: " + id);
        }
    }

    public enum Kind {
        CAST_FORM, EFFECT, MODIFIER, UNKNOWN
    }
}
