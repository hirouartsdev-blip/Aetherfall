package dev.arcanum.visualbridge.visual;

import java.util.Optional;

/** Extension point for future combinations, elements, forms, and custom spellbooks. */
public interface VisualRule {
    String id();

    default int priority() {
        return 0;
    }

    Optional<VisualProfile> resolve(SpellVisualDescriptor spell, ProjectileVisualContext context);
}
