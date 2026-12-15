package dev.arcanum.irons.manacolor;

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
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Server-owned elemental identity shared by mana, the familiar and spell-color snapshots. */
public final class ManaColorProfileStore extends SavedData implements ManaColorSource {
    public static final String DATA_ID = "arcanum_mana_colors";
    private static final String LEGACY_DATA_ID = "arcanum_mana_origins";
    private static final Factory<ManaColorProfileStore> FACTORY =
            new Factory<>(ManaColorProfileStore::new, ManaColorProfileStore::load);

    private final Map<UUID, Integer> colors = new HashMap<>();
    private final Map<UUID, ManaAffinity> affinities = new HashMap<>();
    private final Map<UUID, Integer> originalColors = new HashMap<>();
    private boolean legacyColorImported;
    /** Lets stores written by the earlier broken envelope import retry once without overwriting choices. */
    private boolean legacyColorRecoveryDone;

    public static ManaColorProfileStore get(MinecraftServer server) {
        ManaColorProfileStore store = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
        store.importLegacyColorOnce(server);
        return store;
    }

    @Override
    public OptionalInt colorFor(UUID casterId) {
        if (casterId == null) return OptionalInt.empty();
        Integer rgb = colors.get(casterId);
        return rgb == null ? OptionalInt.empty() : OptionalInt.of(rgb);
    }

    /** Called by the server-side mana-profile owner when a player's personal color changes. */
    public void setColor(UUID playerId, int rgb) {
        if (playerId == null) throw new NullPointerException("playerId");
        colors.put(playerId, ManaColorCache.checkRgb(rgb));
        affinities.put(playerId, ManaAffinity.nearest(rgb));
        setDirty();
    }

    public void setAffinity(UUID playerId, ManaAffinity affinity) {
        if (affinity == null) throw new NullPointerException("affinity");
        setColor(playerId, affinity.rgb());
        affinities.put(playerId, affinity);
    }

    public java.util.Optional<ManaAffinity> affinityFor(UUID playerId) {
        return java.util.Optional.ofNullable(affinities.get(playerId));
    }

    public void clearColor(UUID playerId) {
        if (playerId != null && colors.remove(playerId) != null) {
            affinities.remove(playerId);
            originalColors.remove(playerId);
            setDirty();
        }
    }

    /**
     * Assigns one stable elemental identity to a new player. Existing identities never reroll.
     */
    public OptionalInt ensureColor(UUID playerId) {
        if (playerId == null) throw new NullPointerException("playerId");
        // A failed/unfinished legacy scan must not freeze a random RGB ahead of recoverable data.
        if (!legacyColorRecoveryDone) return OptionalInt.empty();
        Integer current = colors.get(playerId);
        if (current != null) return OptionalInt.of(current);

        ManaAffinity affinity = ManaAffinity.ALL.get(ThreadLocalRandom.current().nextInt(ManaAffinity.ALL.size()));
        int generated = affinity.rgb();
        Integer previous = colors.putIfAbsent(playerId, generated);
        if (previous == null) { affinities.put(playerId, affinity); setDirty(); }
        return OptionalInt.of(previous == null ? generated : previous);
    }

    static boolean isPersonalPaletteColor(int rgb) {
        return ManaAffinity.exact(rgb).isPresent();
    }

    /** Old named/random colors change once to the robe palette; deliberate custom HEX colors survive. */
    private void importColor(UUID playerId, int rgb, ManaAffinity savedAffinity, boolean currentPalette) {
        ManaAffinity affinity = savedAffinity == null
                ? ManaAffinity.legacy(rgb).orElseGet(() -> ManaAffinity.nearest(rgb)) : savedAffinity;
        int effective = currentPalette || ManaAffinity.legacy(rgb).isEmpty() ? rgb : affinity.rgb();
        colors.put(playerId, effective);
        affinities.put(playerId, affinity);
        if (!currentPalette) {
            originalColors.putIfAbsent(playerId, rgb);
            setDirty();
        }
    }

    private void importLegacyColorOnce(MinecraftServer server) {
        if (legacyColorImported && legacyColorRecoveryDone) return;

        Path legacyFile = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve(LEGACY_DATA_ID + ".dat");
        try {
            CompoundTag oldRoot = new CompoundTag();
            if (Files.isRegularFile(legacyFile)) {
                oldRoot = NbtIo.readCompressed(legacyFile, NbtAccounter.unlimitedHeap());
            }
            recoverLegacyColorFields(oldRoot);
        } catch (IOException | RuntimeException ignored) {
            // A bad/partial old file supplies no color. It must never create a fallback color.
            // Keep the recovery pending so a transient read error can be retried on the next lookup.
            legacyColorImported = true;
            setDirty();
        }
    }

    void recoverLegacyColorFields(CompoundTag oldRoot) {
        if (legacyColorImported && legacyColorRecoveryDone) return;
        importLegacyColorFields(oldRoot);
        legacyColorImported = true;
        legacyColorRecoveryDone = true;
        setDirty();
    }

    void importLegacyColorFields(CompoundTag oldRoot) {
        // SavedData's compressed file wraps its saved payload in the data compound.
        CompoundTag payload = oldRoot.contains("data", Tag.TAG_COMPOUND)
                ? oldRoot.getCompound("data")
                : oldRoot;
        ListTag entries = payload.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID("player") || !entry.contains("color", Tag.TAG_INT)) continue;
            int rgb = entry.getInt("color");
            if ((rgb & 0xFF000000) == 0 && !colors.containsKey(entry.getUUID("player")))
                importColor(entry.getUUID("player"), rgb, null, false);
        }
    }

    public static ManaColorProfileStore load(CompoundTag root, HolderLookup.Provider provider) {
        ManaColorProfileStore store = new ManaColorProfileStore();
        store.legacyColorImported = root.getBoolean("legacyColorImported");
        // Older builds persisted legacyColorImported before discovering the nested SavedData payload.
        // Missing recovery flag deliberately causes one guarded rescan on the next server lookup.
        store.legacyColorRecoveryDone = root.getBoolean("legacyColorRecoveryDone");
        boolean currentPalette = root.getInt("paletteVersion") >= ManaAffinity.PALETTE_VERSION;
        ListTag entries = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID("player") || !entry.contains("color", Tag.TAG_INT)) continue;
            int rgb = entry.getInt("color");
            if ((rgb & 0xFF000000) == 0) {
                UUID playerId = entry.getUUID("player");
                store.importColor(playerId, rgb, ManaAffinity.named(entry.getString("affinity")).orElse(null), currentPalette);
                if (entry.contains("originalColor", Tag.TAG_INT)) store.originalColors.put(playerId, entry.getInt("originalColor"));
            }
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        ListTag entries = new ListTag();
        colors.forEach((playerId, rgb) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("player", playerId);
            entry.putInt("color", rgb);
            ManaAffinity affinity = affinities.getOrDefault(playerId, ManaAffinity.nearest(rgb));
            entry.putString("affinity", affinity.id());
            entry.putBoolean("customColor", affinity.rgb() != rgb);
            if (originalColors.containsKey(playerId)) entry.putInt("originalColor", originalColors.get(playerId));
            entries.add(entry);
        });
        root.put("players", entries);
        root.putInt("paletteVersion", ManaAffinity.PALETTE_VERSION);
        root.putBoolean("legacyColorImported", legacyColorImported);
        root.putBoolean("legacyColorRecoveryDone", legacyColorRecoveryDone);
        return root;
    }
}
