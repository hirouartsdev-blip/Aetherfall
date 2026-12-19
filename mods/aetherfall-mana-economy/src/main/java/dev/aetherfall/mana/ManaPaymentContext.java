package dev.aetherfall.mana;

import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Optional, read-only detection of Arcanum's exact-price payment transaction. */
public final class ManaPaymentContext {
    private static final List<Method> CURRENT = findCurrentMethods();

    public static boolean frozen(ServerPlayer player) {
        if (player == null || ManaEconomy.BASELINE) return false;
        for (Method method : CURRENT) {
            try {
                if (method.invoke(null, player) != null) return true;
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot inspect the Arcanum frozen payment contract", failure);
            }
        }
        return false;
    }

    private static List<Method> findCurrentMethods() {
        var methods = new ArrayList<Method>();
        for (String name : List.of("dev.arcanum.irons.nativefireball.NativeFireballPayment",
                "dev.arcanum.irons.nativetuning.NativeTuningPayment")) {
            try {
                methods.add(Class.forName(name).getMethod("current", ServerPlayer.class));
            } catch (ClassNotFoundException absent) {
                // The integration also supports Iron's alone; no Arcanum class is bundled.
            } catch (ReflectiveOperationException incompatible) {
                throw new IllegalStateException("Unsupported Arcanum payment-context API: " + name, incompatible);
            }
        }
        return List.copyOf(methods);
    }

    private ManaPaymentContext() {}
}
