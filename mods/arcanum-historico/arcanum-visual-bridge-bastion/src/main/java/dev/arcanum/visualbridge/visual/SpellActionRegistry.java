package dev.arcanum.visualbridge.visual;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Explicit Ars glyph to spell-action associations. Actions choose the silhouette;
 * {@link ElementalStyle} only supplies palette and secondary layers.
 */
public final class SpellActionRegistry {
    private static final SpellActionRegistry DEFAULTS = createDefaults();
    private final Map<String, SpellVisualKey.Action> actions = new HashMap<>();

    public static SpellActionRegistry defaults() {
        return DEFAULTS;
    }

    /** Add or replace an exact registry-ID association; no name guessing is performed. */
    public synchronized void register(String glyphId, SpellVisualKey.Action action) {
        new GlyphNode(glyphId, GlyphNode.Kind.EFFECT);
        actions.put(glyphId, Objects.requireNonNull(action, "action"));
    }

    /**
     * Multiple copies of one action remain one action. Conflicting strong actions
     * are ambiguous and fail closed instead of selecting an unrelated silhouette.
     */
    public synchronized Optional<SpellVisualKey.Action> resolve(SpellVisualDescriptor spell) {
        return analyze(spell).optionalAction();
    }

    public synchronized boolean ambiguous(SpellVisualDescriptor spell) {
        return analyze(spell).ambiguous();
    }

    private Resolution analyze(SpellVisualDescriptor spell) {
        SpellVisualKey.Action selected = null;
        for (SpellVisualDescriptor.OwnedGlyph effect : spell.effects()) {
            SpellVisualKey.Action found = actions.get(effect.id());
            if (found == null) continue;
            if (selected != null && selected != found) return new Resolution(null, true);
            selected = found;
        }
        return new Resolution(selected, false);
    }

    private record Resolution(SpellVisualKey.Action action, boolean ambiguous) {
        Optional<SpellVisualKey.Action> optionalAction() { return Optional.ofNullable(action); }
    }

    private static SpellActionRegistry createDefaults() {
        var registry = new SpellActionRegistry();
        registry.register("arcanum_visual_bridge:glyph_hurricane", SpellVisualKey.Action.HURRICANE);
        registry.register("ars_nouveau:glyph_crush", SpellVisualKey.Action.CRUSH);
        registry.register("arcanum_visual_bridge:glyph_fracture", SpellVisualKey.Action.FRACTURE_LINE);
        registry.register("arcanum_visual_bridge:glyph_stone_spires", SpellVisualKey.Action.STONE_SPIRES);
        return registry;
    }
}
