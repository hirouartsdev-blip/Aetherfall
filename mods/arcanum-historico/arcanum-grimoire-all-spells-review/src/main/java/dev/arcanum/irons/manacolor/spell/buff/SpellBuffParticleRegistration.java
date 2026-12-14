package dev.arcanum.irons.manacolor.spell.buff;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
public final class SpellBuffParticleRegistration {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.PARTICLE_TYPE, ResourceLocation.fromNamespaceAndPath("arcanum", "spell_buff_particle"), () -> SpellBuffParticleOptions.TYPE);
    }
    private SpellBuffParticleRegistration() { }
}
