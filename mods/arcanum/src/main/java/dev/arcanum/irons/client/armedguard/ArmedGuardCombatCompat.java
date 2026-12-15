package dev.arcanum.irons.client.armedguard;

import java.lang.reflect.Method;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.Minecraft;

/** Optional Better Combat interface lookup, cached once and never required on a server. */
final class ArmedGuardCombatCompat {
    private static final Method SWING = findSwingMethod();

    static boolean isWeaponSwingInProgress(Player player) {
        Minecraft minecraft = Minecraft.getInstance();
        if (player != minecraft.player || SWING == null || !SWING.getDeclaringClass().isInstance(minecraft)) return false;
        try { return Boolean.TRUE.equals(SWING.invoke(minecraft)); }
        catch (ReflectiveOperationException | LinkageError ignored) { return false; }
    }

    private static Method findSwingMethod() {
        try { return Class.forName("net.bettercombat.api.MinecraftClient_BetterCombat", false,
                ArmedGuardCombatCompat.class.getClassLoader()).getMethod("isWeaponSwingInProgress"); }
        catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }

    private ArmedGuardCombatCompat() {}
}
