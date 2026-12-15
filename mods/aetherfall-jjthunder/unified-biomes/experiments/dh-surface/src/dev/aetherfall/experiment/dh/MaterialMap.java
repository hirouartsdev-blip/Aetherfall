package dev.aetherfall.experiment.dh;

import com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.world.ServerLevelWrapper_neoforge;
import com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IServerLevelWrapper;
import java.nio.file.Path;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

/** Optional persistent material map; missing entries always use the original DH path. */
public final class MaterialMap {
    public static final LongAdder HITS = new LongAdder();
    public static final LongAdder FALLBACKS = new LongAdder();
    public static final LongAdder OBSERVATIONS = new LongAdder();
    private static final WeakHashMap<IServerLevelWrapper, LearnedMaterialCache> SESSIONS = new WeakHashMap<>();

    private MaterialMap() {}

    public static IBlockStateWrapper find(IBiomeWrapper biome, IServerLevelWrapper level) {
        LearnedMaterialCache cache = session(level);
        String state = cache == null ? null : cache.lookup(biome.getSerialString());
        if (state != null) {
            try {
                IBlockStateWrapper wrapper = BlockStateWrapper_neoforge.deserialize(state, level);
                if (wrapper != null && !wrapper.isAir()) {
                    HITS.increment();
                    return wrapper;
                }
            } catch (Exception invalidEntry) {
                // Missing block/mod or invalid data must use the original path.
            }
        }
        FALLBACKS.increment();
        return null;
    }

    public static void observe(IBiomeWrapper biome, IBlockStateWrapper state, IServerLevelWrapper level) {
        LearnedMaterialCache cache = session(level);
        if (cache != null && state != null && !state.isAir()) {
            cache.record(biome.getSerialString(), state.getSerialString());
            OBSERVATIONS.increment();
        }
    }

    public static void close(IServerLevelWrapper level) {
        LearnedMaterialCache cache;
        synchronized (SESSIONS) { cache = SESSIONS.remove(level); }
        if (cache != null) {
            try { cache.flush(); } catch (Exception ignored) { /* No generation failure on cache I/O. */ }
        }
    }

    private static LearnedMaterialCache session(IServerLevelWrapper wrapper) {
        synchronized (SESSIONS) {
            if (SESSIONS.containsKey(wrapper)) return SESSIONS.get(wrapper);
            LearnedMaterialCache cache = null;
            try {
                String fingerprint = System.getProperty("aetherfall.dh.worldgenFingerprint", "");
                if (fingerprint.matches("[0-9a-fA-F]{64}") && wrapper instanceof ServerLevelWrapper_neoforge wrapped) {
                    ServerLevel level = wrapped.getWrappedMcObject();
                    Path world = level.getServer().getWorldPath(LevelResource.ROOT).toRealPath();
                    String selectedPacks = level.getServer().getPackRepository().getSelectedIds().toString();
                    var scope = new LearnedMaterialCache.Scope(world + "|" + selectedPacks,
                        level.getSeed(), level.dimension().location().toString(), fingerprint.toLowerCase(), "3.3.3");
                    cache = new LearnedMaterialCache(world.resolve("aetherfall-cache/dh-materials"), scope);
                }
            } catch (Exception invalidScope) { /* Disabled rather than guessing context. */ }
            SESSIONS.put(wrapper, cache);
            return cache;
        }
    }
}
