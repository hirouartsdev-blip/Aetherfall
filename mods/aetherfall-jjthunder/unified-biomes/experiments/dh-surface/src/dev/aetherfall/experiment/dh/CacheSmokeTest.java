package dev.aetherfall.experiment.dh;

import java.nio.file.Files;
import java.nio.file.Path;

/** Exercises disk state and context isolation only; does not launch Minecraft. */
public final class CacheSmokeTest {
    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]).toAbsolutePath();
        var scope = new LearnedMaterialCache.Scope("test-world", 123, "minecraft:overworld", "a".repeat(64), "3.3.3");
        var cache = new LearnedMaterialCache(directory, scope);
        if (cache.lookup("test:unknown") != null) throw new AssertionError("Unknown should fall back");
        cache.record("test:forest", "minecraft:grass_block{snowy:false}");
        cache.flush();
        var reloaded = new LearnedMaterialCache(directory, scope);
        if (!"minecraft:grass_block{snowy:false}".equals(reloaded.lookup("test:forest"))) throw new AssertionError("Reload lost state");
        var changedSeed = new LearnedMaterialCache(directory,
            new LearnedMaterialCache.Scope("test-world", 456, "minecraft:overworld", "a".repeat(64), "3.3.3"));
        if (changedSeed.lookup("test:forest") != null) throw new AssertionError("Seed scope leaked");
        var changedWorldgen = new LearnedMaterialCache(directory,
            new LearnedMaterialCache.Scope("test-world", 123, "minecraft:overworld", "b".repeat(64), "3.3.3"));
        if (changedWorldgen.lookup("test:forest") != null) throw new AssertionError("Worldgen scope leaked");
        Files.writeString(cache.file(), "invalid cache data");
        var corrupted = new LearnedMaterialCache(directory, scope);
        if (corrupted.lookup("test:forest") != null) throw new AssertionError("Corrupt cache must fall back");
        cache.record("test:forest", "minecraft:podzol{}");
        cache.flush();
        System.out.println("CACHE_SMOKE_PASSED: persistence, unknown fallback, seed+worldgen isolation, corruption fallback");
    }
}
