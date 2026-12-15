package dev.arcanum.irons.hurricane.field;

import net.neoforged.fml.ModList;

import java.util.UUID;

/** Common-side entry points for optional rigid-body support. */
public final class HurricanePhysics {
    private static final String SABLE_MOD_ID = "sable";

    private HurricanePhysics() { }

    /** Safe to call during startup whether or not Sable is installed. */
    public static void register() {
        if (ModList.get().isLoaded(SABLE_MOD_ID)) SableHurricaneAdapter.register();
    }

    /** Drops adapter bookkeeping when the corresponding field entity is removed. */
    public static void stop(UUID fieldId) {
        if (fieldId != null && ModList.get().isLoaded(SABLE_MOD_ID)) SableHurricaneAdapter.stop(fieldId);
    }
}
