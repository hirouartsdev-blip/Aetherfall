package dev.arcanum.visualbridge.visual;

import java.util.Objects;

/**
 * Separates a spell's action from its element palette. A fire element can tint a
 * hurricane, for example, without turning the hurricane into a fireball.
 */
public record SpellVisualKey(Action action, ElementalStyle elements) {
    private static final String PREFIX = "arcanum_visual_bridge:spell_";

    public enum Action { HURRICANE, CRUSH, FRACTURE_LINE, STONE_SPIRES }

    public SpellVisualKey {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(elements, "elements");
    }

    public String encode() {
        return PREFIX + action.name().toLowerCase(java.util.Locale.ROOT) + "_" + elements.mask();
    }

    public static SpellVisualKey parse(String key) {
        if (key == null || !key.startsWith(PREFIX)) return null;
        String tail = key.substring(PREFIX.length());
        for (Action action : Action.values()) {
            String actionPrefix = action.name().toLowerCase(java.util.Locale.ROOT) + "_";
            if (!tail.startsWith(actionPrefix)) continue;
            try {
                int mask = Integer.parseInt(tail.substring(actionPrefix.length()));
                return new SpellVisualKey(action, new ElementalStyle(mask));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    public static boolean supported(String key) {
        return ElementalStyle.supported(key) || parse(key) != null;
    }
}
