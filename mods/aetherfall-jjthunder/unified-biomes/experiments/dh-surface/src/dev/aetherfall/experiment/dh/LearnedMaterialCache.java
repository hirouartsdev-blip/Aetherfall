package dev.aetherfall.experiment.dh;

import com.google.gson.Gson;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/** Small, independent cache suitable for a unit test without Minecraft booting. */
public final class LearnedMaterialCache {
    public record Scope(String worldIdentity, long seed, String dimension,
                        String worldgenFingerprint, String dhVersion) {
        public Scope {
            if (worldIdentity == null || worldIdentity.isBlank() || dimension == null
                || dimension.isBlank() || worldgenFingerprint == null
                || !worldgenFingerprint.matches("[0-9a-fA-F]{64}")) {
                throw new IllegalArgumentException("Unverified material-cache scope");
            }
        }
    }
    private record Document(int schema, Scope scope, Map<String, String> entries) {}
    private static final Gson GSON = new Gson();
    private final Scope scope;
    private final Path file;
    private final Map<String, String> entries = new HashMap<>();
    private boolean dirty;

    public LearnedMaterialCache(Path directory, Scope scope) throws Exception {
        this.scope = scope;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        String key = HexFormat.of().formatHex(digest.digest(GSON.toJson(scope).getBytes(StandardCharsets.UTF_8)));
        file = directory.resolve(key + ".json");
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                Document document = GSON.fromJson(reader, Document.class);
                if (document != null && document.schema == 1 && scope.equals(document.scope)
                    && document.entries != null) {
                    document.entries.forEach((biome, state) -> {
                        if (biome != null && state != null && !biome.isBlank() && !state.isBlank()) {
                            entries.put(biome, state);
                        }
                    });
                }
            } catch (Exception invalidCache) {
                // Corrupt/stale files must behave exactly like a cold cache.
            }
        }
    }

    public synchronized String lookup(String biome) { return entries.get(biome); }

    public synchronized void record(String biome, String state) {
        if (biome == null || state == null || biome.isBlank() || state.isBlank()) return;
        String previous = entries.put(biome, state);
        if (!state.equals(previous)) dirty = true;
    }

    public synchronized void flush() throws Exception {
        if (!dirty) return;
        Files.createDirectories(file.getParent());
        Path pending = Files.createTempFile(file.getParent(), "material-", ".pending");
        try {
            Files.writeString(pending, GSON.toJson(new Document(1, scope, Map.copyOf(entries))), StandardCharsets.UTF_8);
            try { Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } finally { Files.deleteIfExists(pending); }
    }

    public Path file() { return file; }
}
