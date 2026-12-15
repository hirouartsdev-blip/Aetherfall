package dev.arcanum.irons.tuning;

import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** Server-created immutable cast data, held by the spell/controller until commit or cancellation. */
public record TuningCastSnapshot(UUID castId, UUID playerId, UUID bookId, int revision,
                                 ResourceLocation spellId, int level, FireballTuning fireball, int manaCost) {
    public TuningCastSnapshot {
        if (level < 1 || manaCost < 0 || revision < 0) throw new IllegalArgumentException("Invalid cast snapshot");
    }
    public IronManaCostContext.Scope openCostContext() {
        return IronManaCostContext.open(spellId.toString(), level, manaCost);
    }
}
