import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import com.google.gson.*;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.dimension.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.validation.DirectoryValidator;

/** Loads the pack with the actual vanilla 1.21.1 codecs and evaluates terrain. */
public class TerrainProbe {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path packDir = Path.of(args[0]);
        String packName = args.length > 2 ? args[2] : "AetherfallTerrain.zip";
        var repository = ServerPacksSource.createPackRepository(packDir, new DirectoryValidator(path -> false));
        repository.reload();
        var selected = List.of("vanilla", "file/" + packName);
        for (String id : selected) {
            if (!repository.isAvailable(id)) throw new IllegalStateException("Missing pack " + id);
        }
        var config = new WorldDataConfiguration(new DataPackConfig(selected, List.of()), FeatureFlags.VANILLA_SET);
        var init = new WorldLoader.InitConfig(new WorldLoader.PackConfig(repository, config, false, false), Commands.CommandSelection.ALL, 2);
        var result = WorldLoader.load(init,
            context -> new WorldLoader.DataLoadOutput<>("validated", context.datapackDimensions()),
            (resources, reloadable, layers, cookie) -> {
                try {
                    var registries = layers.compositeAccess();
                    var stem = registries.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD);
                    var generator = (NoiseBasedChunkGenerator) stem.generator();
                    var settings = generator.generatorSettings().value();
                    var featureField = net.minecraft.world.level.chunk.ChunkGenerator.class.getDeclaredField("featuresPerStep");
                    featureField.setAccessible(true);
                    ((java.util.function.Supplier<?>) featureField.get(generator)).get();
                    var random = RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), -3598614849250764633L);
                    var dimensions = stem.type().value();
                    if (dimensions.height() != 2096) throw new IllegalStateException("Incorrect world height");
                    if (generator.getSeaLevel() != 63) throw new IllegalStateException("Incorrect sea level");
                    var heightRange = LevelHeightAccessor.create(dimensions.minY(), dimensions.height());
                    var heights = new ArrayList<Map<String, Object>>();
                    for (int x : new int[]{-4096, -2048, 0, 2048, 4096}) {
                        for (int z : new int[]{-4096, -2048, 0, 2048, 4096}) {
                            int y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heightRange, random);
                            heights.add(Map.of("x", x, "z", z, "height", y));
                            System.out.println("TERRAIN_COLUMN " + x + " " + z + " " + y);
                        }
                    }
                    var biomes = new TreeMap<String, Integer>();
                    for (int x = -4096; x <= 4096; x += 256) {
                        for (int z = -4096; z <= 4096; z += 256) {
                            var b = generator.getBiomeSource().getNoiseBiome(x >> 2, 64 >> 2, z >> 2, random.sampler());
                            biomes.merge(b.unwrapKey().orElseThrow().location().toString(), 1, Integer::sum);
                        }
                    }
                    // River biomes are narrow. First use their unchanged 0.9
                    // noise mask to avoid an expensive exhaustive climate scan.
                    var riverPositions = new ArrayList<Map<String, Object>>();
                    var riverNoise = random.getOrCreateNoise(ResourceKey.create(Registries.NOISE, ResourceLocation.parse("minecraft:jagged")));
                    outer:
                    for (int x = -16384; x <= 16384; x += 64) {
                        for (int z = -16384; z <= 16384; z += 64) {
                            if (Math.abs(riverNoise.getValue(x * 2.0, 0, z * 2.0)) >= 0.015) continue;
                            var biome = generator.getBiomeSource().getNoiseBiome(x >> 2, 64 >> 2, z >> 2, random.sampler())
                                .unwrapKey().orElseThrow().location().toString();
                            if (biome.equals("minecraft:river") || biome.equals("minecraft:frozen_river")) {
                                riverPositions.add(Map.of("x", x, "z", z, "biome", biome));
                                if (riverPositions.size() >= 12) break outer;
                            }
                        }
                    }
                    if (riverPositions.isEmpty()) throw new IllegalStateException("No river biome found in mask-filtered 32k survey");
                    var report = new LinkedHashMap<String,Object>();
                    report.put("minecraft", SharedConstants.getCurrentVersion().getName());
                    report.put("registry_load", "passed");
                    report.put("dimension_min_y", dimensions.minY());
                    report.put("dimension_height", dimensions.height());
                    report.put("sea_level", generator.getSeaLevel());
                    report.put("sample_seed", -3598614849250764633L);
                    report.put("terrain_columns", heights);
                    report.put("sampled_biomes_y64", biomes);
                    report.put("river_positions", riverPositions);
                    report.put("biome_feature_order", "passed");
                    report.put("scope", "vanilla 1.21.1 registry loading and noise evaluation; full modded client remains separate");
                    return report;
                } catch (ReflectiveOperationException ex) {
                    throw new RuntimeException(ex);
                } finally {
                    resources.close();
                }
            }, Util.backgroundExecutor(), Runnable::run).get(180, TimeUnit.SECONDS);
        Files.writeString(Path.of(args[1]), new GsonBuilder().setPrettyPrinting().create().toJson(result) + "\n");
        System.out.println("TERRAIN_PROBE_PASSED");
        System.exit(0);
    }
}
