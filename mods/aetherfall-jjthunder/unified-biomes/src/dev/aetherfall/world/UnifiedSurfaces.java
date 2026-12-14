package dev.aetherfall.world;

import com.mojang.serialization.MapCodec;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.SurfaceRules;

/** Decode native content surface rules after the original blocks are registered. */
public final class UnifiedSurfaces {
    public static final MapCodec<SurfaceRules.RuleSource> CODEC = SurfaceRules.RuleSource.CODEC.fieldOf("base")
        .xmap(UnifiedSurfaces::compose, source -> source);

    private static SurfaceRules.RuleSource compose(SurfaceRules.RuleSource base) {
        try {
            var bop = (SurfaceRules.RuleSource)Class.forName("biomesoplenty.worldgen.BOPSurfaceRuleData").getMethod("overworld").invoke(null);
            var nature = (SurfaceRules.RuleSource)Class.forName("net.hibiscus.naturespirit.world.NSSurfaceRules").getMethod("makeRules").invoke(null);
            // Native factories contain their biome conditions; explicit namespace
            // guards prevent either factory's fallback claiming unrelated biomes.
            return SurfaceRules.sequence(guard("biomesoplenty", bop), guard("natures_spirit", nature), base);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Failed to initialize incorporated biome surface rules", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private static SurfaceRules.RuleSource guard(String namespace, SurfaceRules.RuleSource source) {
        try (var input = UnifiedSurfaces.class.getResourceAsStream("/aetherfall-unified-palettes.json")) {
            if (input == null) throw new IllegalStateException("Missing biome palette manifest");
            var object = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var keys = new ArrayList<ResourceKey<Biome>>();
            for (var entry : object.entrySet()) for (var id : entry.getValue().getAsJsonArray()) {
                String value = id.getAsString();
                if (value.startsWith(namespace + ":")) keys.add(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(value)));
            }
            return SurfaceRules.ifTrue(SurfaceRules.isBiome(keys.toArray(ResourceKey[]::new)), source);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }
}
