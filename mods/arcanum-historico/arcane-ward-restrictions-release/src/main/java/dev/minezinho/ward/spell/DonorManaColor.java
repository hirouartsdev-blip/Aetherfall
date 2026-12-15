package dev.minezinho.ward.spell;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.OptionalInt;
import java.util.UUID;

/** Optional integration with the installed Arcanum personal-color store. Never uses school or recipient color. */
public final class DonorManaColor {
    public static final int FALLBACK = 0xB48AFF;
    private static boolean resolved;
    private static Method storeGet, colorFor, ensureColor;

    public static int rgb(ServerPlayer donor) {
        resolve();
        if (storeGet != null) {
            try {
                Object store = storeGet.invoke(null, donor.getServer());
                OptionalInt color = (OptionalInt) colorFor.invoke(store, donor.getUUID());
                if (color.isEmpty()) color = (OptionalInt) ensureColor.invoke(store, donor.getUUID());
                if (color.isPresent()) return color.getAsInt() & 0xFFFFFF;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // The spell remains usable when optional Arcanum has a different API or no profile yet.
            }
        }
        return FALLBACK;
    }

    private static void resolve() {
        if (resolved) return;
        resolved = true;
        if (!ModList.get().isLoaded("arcanum")) return;
        try {
            Class<?> store = Class.forName("dev.arcanum.irons.manacolor.ManaColorProfileStore");
            storeGet = store.getMethod("get", MinecraftServer.class);
            colorFor = store.getMethod("colorFor", UUID.class);
            ensureColor = store.getMethod("ensureColor", UUID.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            storeGet = null;
        }
    }
    private DonorManaColor() {}
}
