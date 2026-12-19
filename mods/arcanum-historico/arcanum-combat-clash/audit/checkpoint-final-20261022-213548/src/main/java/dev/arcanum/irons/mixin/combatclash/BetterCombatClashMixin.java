package dev.arcanum.irons.mixin.combatclash;

import dev.arcanum.irons.combatclash.CombatClashModule;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** BC 2.4.0 network entry points. No dependency classes are linked into a dedicated server without BC. */
@Pseudo
@Mixin(targets = "net.bettercombat.network.ServerNetwork", remap = false)
public abstract class BetterCombatClashMixin {
    @Inject(method = "handleAttackAnimation", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void arcanum$recordSwing(@Coerce Object packet, MinecraftServer server, ServerPlayer player, CallbackInfo ci) {
        // Exact supported NeoForge registration uses HandlerThread.MAIN. Reject unexpected off-thread callers.
        if (!server.isSameThread()) { ci.cancel(); return; }
        if (CombatClashModule.suppressAttack(player)) { ci.cancel(); return; }
        CombatClashModule.attackAnimation(player, packet);
    }
    @Inject(method = "handleAttackRequest", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void arcanum$lockDamage(@Coerce Object packet, MinecraftServer server, ServerPlayer player,
                                          ServerGamePacketListenerImpl handler, CallbackInfo ci) {
        if (!server.isSameThread()) { ci.cancel(); return; }
        if (CombatClashModule.suppressAttack(player)) ci.cancel();
    }
}
