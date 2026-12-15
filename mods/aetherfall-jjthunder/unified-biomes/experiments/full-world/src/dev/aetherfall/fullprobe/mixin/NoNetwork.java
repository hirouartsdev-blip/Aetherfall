package dev.aetherfall.fullprobe.mixin;

import java.net.InetAddress;
import java.net.SocketAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(targets="net.minecraft.server.network.ServerConnectionListener",remap=false)
public final class NoNetwork {
    @Inject(method="startTcpServerListener",at=@At("HEAD"),remap=false)
    private void aetherfall$noTcp(InetAddress address,int port,CallbackInfo callback){throw new IllegalStateException("TCP forbidden in private full-world fixture");}
    @Inject(method="startMemoryChannel",at=@At("HEAD"),remap=false)
    private void aetherfall$noMemory(CallbackInfoReturnable<SocketAddress> callback){throw new IllegalStateException("Network channel forbidden in private full-world fixture");}
}
