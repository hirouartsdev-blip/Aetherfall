package dev.aetherfall.probe.mixin;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.neoforge.server.loading.ServerModLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only entry: load mod libraries and codecs, never start a game server. */
@Mixin(targets = "net.minecraft.server.Main", remap = false)
public final class RegistryTestEntry {
    @Inject(method = "main", at = @At("HEAD"), cancellable = true, remap = false)
    private static void aetherfall$registryTest(String[] args, CallbackInfo callback) {
        callback.cancel();
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            ServerModLoader.load();
            throw new IllegalStateException("Test hook did not complete; no server will be started");
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(33);
        }
    }
}
