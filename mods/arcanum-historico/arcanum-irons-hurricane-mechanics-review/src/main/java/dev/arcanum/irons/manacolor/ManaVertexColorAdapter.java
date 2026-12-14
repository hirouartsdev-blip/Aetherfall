package dev.arcanum.irons.manacolor;

import java.util.UUID;
import java.util.OptionalInt;

/** Applies a caster's saved mana RGB to an existing vertex tint, preserving it when no profile exists. */
public final class ManaVertexColorAdapter {
    /** Creates/reads the server-owned caster RGB only after legacy profile recovery is complete. */
    public static OptionalInt snapshotPersonalRgb(UUID casterId, ManaColorProfileStore store) {
        if (casterId == null || store == null) return OptionalInt.empty();
        return store.ensureColor(casterId);
    }

    public static int personalRgbOrOriginal(int originalRgb, UUID casterId, ManaColorSource source) {
        if (casterId == null || source == null) return originalRgb;
        var personalRgb = source.colorFor(casterId);
        if (personalRgb.isEmpty()) return originalRgb;
        return ManaColorCache.checkRgb(personalRgb.getAsInt());
    }

    private ManaVertexColorAdapter() {}
}
