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

/** Server-owned personal mana RGBs, independent of affinity, school, or the legacy mod classes. */
public final class ManaColorProfileStore extends SavedData implements ManaColorSource {
    public static final String DATA_ID = "arcanum_mana_colors";
    private static final String LEGACY_DATA_ID = "arcanum_mana_origins";
    /** Exact personal RGB palette used by the legacy ManaOrigin.roll, independent of Element affinity. */
    private static final int[] PERSONAL_PALETTE = {
             0xFF85CC, 0x75B9FF, 0xB48AFF, 0x80E8A0, 0xFFD77B,
             0xFF7777, 0x79E8EF, 0xF1F3FF, 0x69DBC7, 0xFFB174, 0xE785FF
    };
    private static final Factory<ManaColorProfileStore> FACTORY =
            new Factory<>(ManaColorProfileStore::new, ManaColorProfileStore::load);

    private final Map<UUID, Integer> colors = new HashMap<>();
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
        setDirty();
    }

    public void clearColor(UUID playerId) {
        if (playerId != null && colors.remove(playerId) != null) setDirty();
    }

    /**
     * Gives a new player one stable, individual color from the established mana palette.
     * This does not assign or infer an affinity. Existing and migrated choices always win.
     */
    public OptionalInt ensureColor(UUID playerId) {
        if (playerId == null) throw new NullPointerException("playerId");
        // A failed/unfinished legacy scan must not freeze a random RGB ahead of recoverable data.
        if (!legacyColorRecoveryDone) return OptionalInt.empty();
        Integer current = colors.get(playerId);
        if (current != null) return OptionalInt.of(current);

        int generated = PERSONAL_PALETTE[ThreadLocalRandom.current().nextInt(PERSONAL_PALETTE.length)];
        Integer previous = colors.putIfAbsent(playerId, generated);
        if (previous == null) setDirty();
        return OptionalInt.of(previous == null ? generated : previous);
    }

    static boolean isPersonalPaletteColor(int rgb) {
        for (int color : PERSONAL_PALETTE) if (color == rgb) return true;
        return false;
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
            if ((rgb & 0xFF000000) == 0) colors.putIfAbsent(entry.getUUID("player"), rgb);
        }
    }

    public static ManaColorProfileStore load(CompoundTag root, HolderLookup.Provider provider) {
        ManaColorProfileStore store = new ManaColorProfileStore();
        store.legacyColorImported = root.getBoolean("legacyColorImported");
        // Older builds persisted legacyColorImported before discovering the nested SavedData payload.
        // Missing recovery flag deliberately causes one guarded rescan on the next server lookup.
        store.legacyColorRecoveryDone = root.getBoolean("legacyColorRecoveryDone");
        ListTag entries = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID("player") || !entry.contains("color", Tag.TAG_INT)) continue;
            int rgb = entry.getInt("color");
            if ((rgb & 0xFF000000) == 0) store.colors.put(entry.getUUID("player"), rgb);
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
            entries.add(entry);
        });
        root.put("players", entries);
        root.putBoolean("legacyColorImported", legacyColorImported);
        root.putBoolean("legacyColorRecoveryDone", legacyColorRecoveryDone);
        return root;
    }
}
