package dev.arcanum.irons.manafamiliar;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Persistent per-player spirit visibility; it never creates or stores a world entity. */
public final class ManaFamiliarPreferenceStore extends SavedData {
    public static final String DATA_ID = "arcanum_mana_spirits";
    private static final String LEGACY_DATA_ID = "arcanum_mana_origins";
    private static final Logger LOGGER = Logger.getLogger("arcanum.mana_familiar");
    private static final Factory<ManaFamiliarPreferenceStore> FACTORY =
            new Factory<>(ManaFamiliarPreferenceStore::new, ManaFamiliarPreferenceStore::load);
    private static final Preference DEFAULT = new Preference(true, true);

    private final Map<UUID, Preference> profiles = new HashMap<>();
    private boolean legacyVisibilityRecoveryDone;

    public static ManaFamiliarPreferenceStore get(MinecraftServer server) {
        ManaFamiliarPreferenceStore store = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
        store.recoverLegacyVisibility(server);
        return store;
    }

    /** Empty means the legacy file could not yet be read, so callers must not assume visibility. */
    public Optional<Preference> preferenceFor(UUID playerId) {
        if (playerId == null || !legacyVisibilityRecoveryDone) return Optional.empty();
        return Optional.of(profiles.getOrDefault(playerId, DEFAULT));
    }

    public boolean setVisible(UUID playerId, boolean visible) {
        if (playerId == null || !legacyVisibilityRecoveryDone) return false;
        Preference current = profiles.getOrDefault(playerId, DEFAULT);
        if (!current.eligible()) return false;
        Preference updated = new Preference(true, visible);
        if (!updated.equals(current)) {
            profiles.put(playerId, updated);
            setDirty();
        }
        return true;
    }

    /** Eligibility comes from the world-owned birth profile; a visibility preference cannot grant mana. */
    public boolean setEligible(UUID playerId, boolean eligible) {
        if (playerId == null || !legacyVisibilityRecoveryDone) return false;
        Preference current = profiles.getOrDefault(playerId, DEFAULT);
        if (current.eligible() == eligible) return true;
        // An admin changing a former NO_MANA profile gives it the normal visible familiar.
        // Existing mana users retain their deliberate visibility setting.
        profiles.put(playerId, new Preference(eligible, eligible));
        setDirty();
        return true;
    }

    private void recoverLegacyVisibility(MinecraftServer server) {
        if (legacyVisibilityRecoveryDone) return;
        Path legacyFile = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve(LEGACY_DATA_ID + ".dat");
        try {
            CompoundTag oldRoot = Files.isRegularFile(legacyFile)
                    ? NbtIo.readCompressed(legacyFile, NbtAccounter.unlimitedHeap())
                    : new CompoundTag();
            recoverLegacyVisibility(oldRoot);
        } catch (IOException | RuntimeException error) {
            LOGGER.log(Level.WARNING, "Could not recover the legacy mana familiar visibility yet", error);
        }
    }

    void recoverLegacyVisibility(CompoundTag oldRoot) {
        if (legacyVisibilityRecoveryDone) return;
        CompoundTag payload = oldRoot.contains("data", Tag.TAG_COMPOUND)
                ? oldRoot.getCompound("data")
                : oldRoot;
        ListTag entries = payload.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID("player")) continue;
            boolean eligible = !entry.contains("birthMana", Tag.TAG_INT) || entry.getInt("birthMana") > 0;
            if ("NO_MANA".equals(entry.getString("tier"))) eligible = false;
            boolean visible = eligible && (!entry.contains("visible", Tag.TAG_BYTE) || entry.getBoolean("visible"));
            profiles.putIfAbsent(entry.getUUID("player"), new Preference(eligible, visible));
        }
        legacyVisibilityRecoveryDone = true;
        setDirty();
    }

    public static ManaFamiliarPreferenceStore load(CompoundTag root, HolderLookup.Provider provider) {
        ManaFamiliarPreferenceStore store = new ManaFamiliarPreferenceStore();
        store.legacyVisibilityRecoveryDone = root.getBoolean("legacyVisibilityRecoveryDone");
        ListTag entries = root.getList("spirits", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID("player") || !entry.contains("eligible", Tag.TAG_BYTE)
                    || !entry.contains("visible", Tag.TAG_BYTE)) continue;
            store.profiles.put(entry.getUUID("player"),
                    new Preference(entry.getBoolean("eligible"), entry.getBoolean("visible")));
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        ListTag entries = new ListTag();
        profiles.forEach((playerId, preference) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("player", playerId);
            entry.putBoolean("eligible", preference.eligible());
            entry.putBoolean("visible", preference.visible());
            entries.add(entry);
        });
        root.put("spirits", entries);
        root.putBoolean("legacyVisibilityRecoveryDone", legacyVisibilityRecoveryDone);
        return root;
    }

    public record Preference(boolean eligible, boolean visible) {
        public Preference {
            if (!eligible) visible = false;
        }
    }
}
