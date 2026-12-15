package dev.aetherfall.probe;

import com.google.gson.GsonBuilder;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import com.dtteam.dynamictrees.tree.species.Species;

/** Separate test-only module. Stops before starting a server or accepting an EULA. */
@Mod("aetherfall_world_probe")
public final class FusionProbe {
    public FusionProbe(IEventBus bus) { bus.addListener(this::complete); }
    private void complete(FMLLoadCompleteEvent event) {
        event.enqueueWork(() -> {
            try { run(); System.exit(0); }
            catch (Throwable failure) { failure.printStackTrace(); System.exit(32); }
        });
    }
    private static void run() throws Exception {
        var counts = new TreeMap<String, Long>();
        for (String namespace : List.of("biomesoplenty", "regions_unexplored", "natures_spirit", "dynamictrees", "dtbop", "dtru", "dtnatures_spirit")) {
            long count = BuiltInRegistries.BLOCK.keySet().stream().filter(id -> id.getNamespace().equals(namespace)).count();
            if (count == 0) throw new IllegalStateException("No blocks registered for " + namespace);
            counts.put(namespace, count);
        }
        var species = Species.REGISTRY.getRegistryNames().stream().map(Object::toString).sorted().toList();
        for (String namespace : List.of("dynamictrees", "dtbop", "dtru", "dtnatures_spirit")) {
            if (species.stream().noneMatch(id -> id.startsWith(namespace + ":"))) throw new IllegalStateException("No tree species for " + namespace);
        }
        var repository = ServerPacksSource.createVanillaTrustedRepository();
        ResourcePackLoader.populatePackRepository(repository, PackType.SERVER_DATA, false);
        repository.reload();
        var selected = repository.getAvailableIds().stream().filter(id -> id.equals("vanilla") || id.startsWith("mod") || id.startsWith("neoforge")).toList();
        System.out.println("FUSION_PROBE_PACKS " + selected);
        var config = new WorldDataConfiguration(new DataPackConfig(selected, List.of()), FeatureFlags.VANILLA_SET);
        var init = new WorldLoader.InitConfig(new WorldLoader.PackConfig(repository, config, false, false), Commands.CommandSelection.ALL, 2);
        var result = WorldLoader.load(init, context -> new WorldLoader.DataLoadOutput<>("ok", context.datapackDimensions()),
            (resources, reloadable, layers, cookie) -> {
                try {
                    var registries = layers.compositeAccess();
                    var stem = registries.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD);
                    var generator = (NoiseBasedChunkGenerator)stem.generator();
                    if (!generator.getBiomeSource().getClass().getName().equals("dev.aetherfall.world.UnifiedBiomeSource")) throw new IllegalStateException("Unified biome source not selected");
                    if (stem.type().value().height() != 2096) throw new IllegalStateException("JJThunder height lost");
                    var field = net.minecraft.world.level.chunk.ChunkGenerator.class.getDeclaredField("featuresPerStep");
                    field.setAccessible(true);
                    ((java.util.function.Supplier<?>)field.get(generator)).get();
                    var random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), -3598614849250764633L);
                    var range = LevelHeightAccessor.create(-64, 2096);
                    var chunkTimings = new ArrayList<Map<String, Object>>();
                    var structureManager = new StructureManager(null, new WorldOptions(-3598614849250764633L, false, false), null) {
                        @Override public List<net.minecraft.world.level.levelgen.structure.StructureStart> startsForStructure(ChunkPos pos, java.util.function.Predicate<net.minecraft.world.level.levelgen.structure.Structure> predicate) { return List.of(); }
                    };
                    for (int cx : new int[]{0, 1, -256}) {
                        var chunk = new net.minecraft.world.level.chunk.ProtoChunk(new ChunkPos(cx, -256), net.minecraft.world.level.chunk.UpgradeData.EMPTY, range, registries.registryOrThrow(Registries.BIOME), null);
                        long start = System.nanoTime();
                        generator.createBiomes(random, net.minecraft.world.level.levelgen.blending.Blender.empty(), structureManager, chunk).join();
                        chunk.setPersistedStatus(net.minecraft.world.level.chunk.status.ChunkStatus.BIOMES);
                        long biomesDone = System.nanoTime();
                        generator.fillFromNoise(net.minecraft.world.level.levelgen.blending.Blender.empty(), random, structureManager, chunk).join();
                        chunk.setPersistedStatus(net.minecraft.world.level.chunk.status.ChunkStatus.NOISE);
                        long noiseDone = System.nanoTime();
                        var manager = new net.minecraft.world.level.biome.BiomeManager(chunk::getNoiseBiome, -3598614849250764633L);
                        generator.buildSurface(chunk, new WorldGenerationContext(generator, range), random, structureManager, manager, registries.registryOrThrow(Registries.BIOME), net.minecraft.world.level.levelgen.blending.Blender.empty());
                        long surfaceDone = System.nanoTime();
                        var timing = new LinkedHashMap<String, Object>(Map.of("chunk_x", cx, "chunk_z", -256, "biomes_ms", (biomesDone-start)/1e6, "noise_ms", (noiseDone-biomesDone)/1e6, "surface_ms", (surfaceDone-noiseDone)/1e6));
                        if (Boolean.getBoolean("aetherfall.probe.hashes")) {
                            try {
                                var blockDigest = java.security.MessageDigest.getInstance("SHA-256");
                                var biomeDigest = java.security.MessageDigest.getInstance("SHA-256");
                                var bytes = java.nio.ByteBuffer.allocate(4);
                                var pos = new net.minecraft.core.BlockPos.MutableBlockPos();
                                for (int bx = 0; bx < 16; bx++) for (int bz = 0; bz < 16; bz++) for (int by = -64; by < 2032; by++) {
                                    bytes.putInt(0, net.minecraft.world.level.block.Block.getId(chunk.getBlockState(pos.set(cx*16+bx, by, -4096+bz))));
                                    blockDigest.update(bytes.array());
                                }
                                for (int bx = 0; bx < 4; bx++) for (int bz = 0; bz < 4; bz++) for (int by = -16; by < 508; by++) {
                                    biomeDigest.update(chunk.getNoiseBiome(cx*4+bx, by, -1024+bz).unwrapKey().orElseThrow().location().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                                }
                                timing.put("block_sha256", java.util.HexFormat.of().formatHex(blockDigest.digest()));
                                timing.put("biome_sha256", java.util.HexFormat.of().formatHex(biomeDigest.digest()));
                            } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
                        }
                        chunkTimings.add(timing);
                        System.out.println("FUSION_CHUNK " + timing);
                    }
                    var heights = new ArrayList<Integer>();
                    for (int x : new int[]{-4096, 0, 4096}) heights.add(generator.getBaseHeight(x, -4096, Heightmap.Types.WORLD_SURFACE_WG, range, random));
                    if (!heights.equals(List.of(135, 79, 68))) throw new IllegalStateException("JJThunder relief changed: " + heights);
                    var river = generator.getBiomeSource().getNoiseBiome(-16384 >> 2, 16, -8768 >> 2, random.sampler()).unwrapKey().orElseThrow().location().toString();
                    if (!river.equals("minecraft:river")) throw new IllegalStateException("JJThunder river changed: " + river);
                    var sampled = new TreeMap<String, Integer>();
                    for (int x = -8192; x <= 8192; x += 128) for (int z = -8192; z <= 8192; z += 128) {
                        var id = generator.getBiomeSource().getNoiseBiome(x >> 2, 64 >> 2, z >> 2, random.sampler()).unwrapKey().orElseThrow().location().toString();
                        sampled.merge(id, 1, Integer::sum);
                    }
                    var report = new LinkedHashMap<String, Object>();
                    report.put("registry_load", "passed");
                    report.put("biome_feature_order", "passed");
                    report.put("block_counts", counts);
                    report.put("tree_species", species);
                    report.put("possible_biomes", generator.getBiomeSource().possibleBiomes().size());
                    report.put("sampled_biomes", sampled);
                    report.put("height_samples", heights);
                    report.put("chunk_noise_surface_timings", chunkTimings);
                    report.put("original_relief_and_river", "passed");
                    report.put("dimension_height", 2096);
                    return report;
                } catch (ReflectiveOperationException failure) {
                    throw new RuntimeException(failure);
                } finally { resources.close(); }
            }, Util.backgroundExecutor(), Runnable::run).get(180, TimeUnit.SECONDS);
        Files.writeString(Path.of("fusion-probe-result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
        System.out.println("FUSION_PROBE_PASSED");
    }
}
