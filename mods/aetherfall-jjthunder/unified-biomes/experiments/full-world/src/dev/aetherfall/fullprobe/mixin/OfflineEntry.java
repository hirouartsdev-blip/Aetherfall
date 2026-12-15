package dev.aetherfall.fullprobe.mixin;

import dev.aetherfall.fullprobe.FullWorldHarness;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.neoforge.server.loading.ServerModLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.server.Main",remap=false)
public final class OfflineEntry {
    @Inject(method="main",at=@At("HEAD"),cancellable=true,remap=false)
    private static void aetherfall$offline(String[] args,CallbackInfo callback) {
        callback.cancel();
        try {
            SharedConstants.tryDetectVersion();Bootstrap.bootStrap();ServerModLoader.load();
            FullWorldHarness.runFromMain();System.exit(0);
        } catch(Throwable failure){failure.printStackTrace();System.exit(40);}
    }
}
