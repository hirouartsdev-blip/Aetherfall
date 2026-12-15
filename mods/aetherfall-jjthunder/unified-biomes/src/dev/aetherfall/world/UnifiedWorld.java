package dev.aetherfall.world;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.LoggerFactory;

@Mod(UnifiedWorld.ID)
public final class UnifiedWorld {
    public static final String ID = "aetherfall_jjthunder";
    private static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES = DeferredRegister.create(Registries.BIOME_SOURCE, ID);
    private static final DeferredRegister<MapCodec<? extends SurfaceRules.RuleSource>> SURFACES = DeferredRegister.create(Registries.MATERIAL_RULE, ID);
    static {
        BIOME_SOURCES.register("unified", () -> UnifiedBiomeSource.CODEC);
        SURFACES.register("content_surfaces", () -> UnifiedSurfaces.CODEC);
    }
    public UnifiedWorld(IEventBus bus) {
        com.dtteam.dynamictrees.deserialization.deserializer.SoundTypeDeserializer.registerSoundType(
            net.minecraft.resources.ResourceLocation.withDefaultNamespace("cherry_wood"), net.minecraft.world.level.block.SoundType.CHERRY_WOOD);
        BIOME_SOURCES.register(bus);
        SURFACES.register(bus);
        LoggerFactory.getLogger(ID).info("Unified JJThunder relief, content biomes and Dynamic Trees integration initialized");
    }
}
