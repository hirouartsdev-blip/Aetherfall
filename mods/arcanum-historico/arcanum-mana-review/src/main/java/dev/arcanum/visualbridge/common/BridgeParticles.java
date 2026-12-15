package dev.arcanum.visualbridge.common;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Our particle behaviour; sprites are resolved from Minecraft at runtime. */
public final class BridgeParticles {
    private static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, ArcanumVisualBridge.MOD_ID);
    public static final DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> VORTEX_CLOUD =
            TYPES.register("vortex_cloud", () -> new SimpleParticleType(false));
    public static void register(IEventBus bus) { TYPES.register(bus); }
    private BridgeParticles() {}
}
