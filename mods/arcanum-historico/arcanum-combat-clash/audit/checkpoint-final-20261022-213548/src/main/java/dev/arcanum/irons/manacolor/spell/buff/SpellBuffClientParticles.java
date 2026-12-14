package dev.arcanum.irons.manacolor.spell.buff;

import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SpellBuffClientParticles {
    @SubscribeEvent public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpecial(SpellBuffParticleOptions.TYPE, (options, world, x, y, z, dx, dy, dz) -> {
            try (var ignored = SpellManaColorContext.push(options.color())) {
                return Minecraft.getInstance().particleEngine.createParticle(options.original(), x, y, z, dx, dy, dz);
            }
        });
    }
    private SpellBuffClientParticles() { }
}
