package dev.aetherfall.fullprobe;

import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ServicesKeySet;
import com.mojang.serialization.Lifecycle;
import java.net.Proxy;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.SystemReport;
import net.minecraft.Util;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.server.*;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.debugchart.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Private offline fixture. Never copy this test mod into a playable instance. */
@Mod("aetherfall_full_world_probe")
public final class FullWorldHarness {
    private static final long SEED = Long.getLong("aetherfall.full.seed", -3598614849250764633L);
    private static final Map<String,Object> REPORT = new LinkedHashMap<>();
    private static final Path REPORT_PATH = Path.of("full-world-result.json");

    public FullWorldHarness() {}

    public static void runFromMain() throws Exception {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path expected = Path.of(System.getProperty("aetherfall.full.root", "MISSING")).toAbsolutePath().normalize();
        if (!cwd.equals(expected) || !Files.readString(cwd.resolve("FULL_WORLD_TEST_ONLY.txt")).equals("AETHERFALL_PRIVATE_OFFLINE_FIXTURE\n"))
            throw new IllegalStateException("Refusing to run outside the isolated full-world fixture");
        if (Files.exists(cwd.resolve("eula.txt"))) throw new IllegalStateException("Fixture must not contain eula.txt");
        REPORT.put("status", "loading");
        REPORT.put("seed", SEED);
        REPORT.put("scope", "Real ChunkMap pipeline through FULL: structures, carvers, biome modifiers, decorations and lighting; no client renderer/network");
        REPORT.put("network", "Forbidden by test-only mixins");
        REPORT.put("eula", "Never read, accepted or written by this fixture");
        saveReport();

        var repository = ServerPacksSource.createVanillaTrustedRepository();
        ResourcePackLoader.populatePackRepository(repository, PackType.SERVER_DATA, false);
        repository.reload();
        var selected = repository.getAvailableIds().stream().filter(id -> id.equals("vanilla") || id.startsWith("mod") || id.startsWith("neoforge")).toList();
        var config = new WorldDataConfiguration(new DataPackConfig(selected, List.of()), FeatureFlags.VANILLA_SET);
        var init = new WorldLoader.InitConfig(new WorldLoader.PackConfig(repository, config, false, false), Commands.CommandSelection.ALL, 2);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
        var settings = new LevelSettings("Private full chunk fixture", GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, config);
        WorldStem stem = WorldLoader.load(init, context -> {
            var primary = new PrimaryLevelData(settings, new WorldOptions(SEED, true, false), PrimaryLevelData.SpecialWorldProperty.NONE, Lifecycle.experimental());
            // Avoid a spawn-biome search and automatic spawn chunk generation.
            primary.setInitialized(true);
            primary.setSpawn(new BlockPos(0, 80, 0), 0f);
            return new WorldLoader.DataLoadOutput<>(primary, context.datapackDimensions());
        }, (resources, reloadable, layers, primary) -> new WorldStem(resources, reloadable, layers, primary), Util.backgroundExecutor(), Runnable::run).get(180, TimeUnit.SECONDS);

        var storage = LevelStorageSource.createDefault(cwd.resolve("worlds")).validateAndCreateAccess("fixture-" + UUID.randomUUID());
        Progress progress = new Progress();
        FixtureServer server = null;
        try {
            server = new FixtureServer(storage, repository, stem, progress);
            server.initializeFixture();
            REPORT.put("status", "initialized");
            REPORT.put("biome_modifiers", "Applied by ServerLifecycleHooks.handleServerAboutToStart before level construction");
            REPORT.put("dimension_height", server.overworld().getHeight());
            var generator = server.overworld().getChunkSource().getGenerator();
            if (!generator.getBiomeSource().getClass().getName().equals("dev.aetherfall.world.UnifiedBiomeSource")) throw new IllegalStateException("Wrong biome source");
            if (server.overworld().getHeight() != 2096) throw new IllegalStateException("Wrong world height");
            // After biome modifiers NeoForge refreshes this supplier. Validate the actual feature order.
            var field = net.minecraft.world.level.chunk.ChunkGenerator.class.getDeclaredField("featuresPerStep");
            field.setAccessible(true);
            ((java.util.function.Supplier<?>)field.get(generator)).get();
            REPORT.put("feature_order_after_modifiers", "passed");
            saveReport();

            var chunks = new ArrayList<Map<String,Object>>();
            String coords = System.getProperty("aetherfall.full.chunks", "0,-256");
            if (Boolean.getBoolean("aetherfall.full.initializeOnly")) {
                REPORT.put("status", "initialization_passed");
            } else {
                for (String pair : coords.split(";")) {
                    String[] values = pair.split(",");
                    if (values.length != 2) throw new IllegalArgumentException("Chunk format must be x,z;x,z");
                    int x = Integer.parseInt(values[0].trim()), z = Integer.parseInt(values[1].trim());
                    System.out.println("FULL_WORLD_REQUEST " + x + "," + z);
                    long start = System.nanoTime();
                    ChunkAccess chunk = server.overworld().getChunkSource().getChunk(x,z,ChunkStatus.FULL,true);
                    double ms = (System.nanoTime()-start)/1e6;
                    if (!(chunk instanceof LevelChunk) || chunk.getPersistedStatus() != ChunkStatus.FULL || !chunk.isLightCorrect()) throw new IllegalStateException("Incomplete or unlit chunk " + chunk.getPos());
                    var info = summarize(chunk);
                    info.put("full_generation_ms", ms);
                    chunks.add(info);
                    REPORT.put("chunks", chunks);
                    REPORT.put("progress", progress.snapshot());
                    saveReport();
                    System.out.println("FULL_WORLD_CHUNK " + new GsonBuilder().create().toJson(info));
                }
                REPORT.put("status", "passed");
            }
            REPORT.put("progress", progress.snapshot());
            saveReport();
            System.out.println("FULL_WORLD_PROBE_PASSED");
        } catch (Throwable failure) {
            REPORT.put("status", "failed"); REPORT.put("error", failure.toString()); REPORT.put("progress", progress.snapshot()); saveReport();
            throw failure;
        } finally {
            if (server != null) server.closeFixture();
            else { storage.close(); stem.close(); }
        }
        if (Files.exists(cwd.resolve("eula.txt"))) throw new IllegalStateException("Unexpected EULA file after fixture");
    }

    private static Map<String,Object> summarize(ChunkAccess chunk) throws Exception {
        var info = new LinkedHashMap<String,Object>();
        info.put("chunk_x",chunk.getPos().x); info.put("chunk_z",chunk.getPos().z);
        info.put("status",chunk.getPersistedStatus().toString()); info.put("light_correct",chunk.isLightCorrect());
        var counts = new TreeMap<String,Long>(); var digest=MessageDigest.getInstance("SHA-256");
        long branches=0, leaves=0, nonair=0; int nonairSections=0;
        for (var section : chunk.getSections()) {
            if (!section.hasOnlyAir()) nonairSections++;
            for (int y=0;y<16;y++) for (int z=0;z<16;z++) for (int x=0;x<16;x++) {
                var state=section.getBlockState(x,y,z); int id=Block.getId(state);
                digest.update((byte)(id>>>24));digest.update((byte)(id>>>16));digest.update((byte)(id>>>8));digest.update((byte)id);
                if (!state.isAir()) {
                    nonair++;
                    counts.merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace(),1L,Long::sum);
                    String type=state.getBlock().getClass().getName();
                    if (type.contains("Branch")) branches++;
                    if (type.contains("Leaves")) leaves++;
                }
            }
        }
        info.put("block_state_sha256",HexFormat.of().formatHex(digest.digest()));
        info.put("nonair_blocks",nonair);info.put("nonair_sections",nonairSections);
        info.put("blocks_by_namespace",counts);info.put("branch_blocks",branches);info.put("leaf_blocks",leaves);
        info.put("structure_starts",chunk.getAllStarts().entrySet().stream().filter(e->e.getValue().isValid()).map(e->e.getKey().toString()).toList());
        return info;
    }

    private static void saveReport() throws java.io.IOException {
        Files.writeString(REPORT_PATH,new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
    }

    private static final class Progress implements ChunkProgressListener {
        private final ConcurrentHashMap<String,java.util.concurrent.atomic.LongAdder> counts=new ConcurrentHashMap<>();
        private final long start=System.nanoTime(); private long lastPrint;
        public void updateSpawnPos(ChunkPos pos) {}
        public void start() {} public void stop() {}
        public synchronized void onStatusChange(ChunkPos pos,ChunkStatus status) {
            if(status==null)return;
            counts.computeIfAbsent(status.toString(),key->new java.util.concurrent.atomic.LongAdder()).increment();
            long now=System.nanoTime();
            if(now-lastPrint>10_000_000_000L){lastPrint=now;System.out.println("FULL_WORLD_PROGRESS elapsed_ms="+(now-start)/1e6+" "+snapshot());}
        }
        Map<String,Long> snapshot(){var result=new TreeMap<String,Long>();counts.forEach((key,value)->result.put(key,value.sum()));return result;}
    }

    private static final class FixtureServer extends MinecraftServer {
        private final LocalSampleLogger samples=new LocalSampleLogger(4);
        private final Progress progress;
        private boolean lifecycleStarted;
        FixtureServer(LevelStorageSource.LevelStorageAccess storage,PackRepository repository,WorldStem stem,Progress progress) {
            super(Thread.currentThread(),storage,repository,stem,Proxy.NO_PROXY,DataFixers.getDataFixer(),new Services(null,ServicesKeySet.EMPTY,null,null),radius->progress);
            this.progress=progress;
        }
        void initializeFixture() throws Exception {
            setPlayerList(new PlayerList(this,registries(),playerDataStorage,1){});
            getPlayerList().setViewDistance(2);getPlayerList().setSimulationDistance(2);
            ServerLifecycleHooks.handleServerAboutToStart(this);
            lifecycleStarted=true;
            createLevels(progress);
            ServerLifecycleHooks.handleServerStarting(this);
            ServerLifecycleHooks.handleServerStarted(this);
        }
        void closeFixture() {
            try { if(lifecycleStarted)ServerLifecycleHooks.handleServerStopping(this);stopServer(); }
            finally {if(lifecycleStarted)ServerLifecycleHooks.handleServerStopped(this);}
        }
        protected boolean initServer(){throw new IllegalStateException("Do not start a server loop for the private fixture");}
        public int getOperatorUserPermissionLevel(){return 4;}
        public int getFunctionCompilationLevel(){return 2;}
        public boolean shouldRconBroadcast(){return false;}
        protected SampleLogger getTickTimeLogger(){return samples;}
        public boolean isTickTimeLoggingEnabled(){return false;}
        public SystemReport fillServerSystemReport(SystemReport report){return report;}
        public boolean isDedicatedServer(){return false;}
        public int getRateLimitPacketsPerSecond(){return 0;}
        public boolean isEpollEnabled(){return false;}
        public boolean isCommandBlockEnabled(){return false;}
        public boolean isPublished(){return false;}
        public boolean shouldInformAdmins(){return false;}
        public boolean isSingleplayerOwner(GameProfile profile){return false;}
        public Path getServerDirectory(){return Path.of("").toAbsolutePath();}
    }
}
