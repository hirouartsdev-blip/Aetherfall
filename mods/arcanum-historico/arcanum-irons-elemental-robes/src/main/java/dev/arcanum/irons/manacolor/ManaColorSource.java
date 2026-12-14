package dev.arcanum.irons.manacolor;

import java.util.OptionalInt;
import java.util.UUID;

/** Supplies a mana RGB by the owning player's stable identity. */
@FunctionalInterface
public interface ManaColorSource {
    OptionalInt colorFor(UUID casterId);
}
