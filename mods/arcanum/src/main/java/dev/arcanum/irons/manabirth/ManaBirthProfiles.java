package dev.arcanum.irons.manabirth;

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
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;

/** Birth identity belongs to the world and UUID, surviving death, dimension changes and relogging. */
public final class ManaBirthProfiles extends SavedData {
    public static final String DATA_ID = "arcanum_mana_birth";
    private static final String LEGACY_DATA_ID = "arcanum_mana_origins";
    private static final Logger LOGGER = Logger.getLogger("arcanum.mana_birth");
    private static final Factory<ManaBirthProfiles> FACTORY =
            new Factory<>(ManaBirthProfiles::new, ManaBirthProfiles::load);
    private final Map<UUID, ManaBirthProfile> profiles = new HashMap<>();
    private boolean legacyRecoveryDone;
    private boolean legacyReadFailureLogged;

    public static ManaBirthProfiles get(MinecraftServer server) {
        ManaBirthProfiles store = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
        store.recoverLegacy(server);
        return store;
    }

    public Optional<ManaBirthProfile> profileFor(UUID playerId) {
        return Optional.ofNullable(profiles.get(playerId));
    }

    /** Existing player saves use their actual native reserve if they predate this birth store. */
    public Optional<ManaBirthProfile> ensure(UUID playerId, boolean existingPlayer, double existingBase,
                                            ManaBirthDistribution distribution, RandomGenerator random) {
        ManaBirthProfile current = profiles.get(playerId);
        if (current != null) return Optional.of(current);
        // Never replace a recoverable legacy identity with a new roll after a transient read failure.
        if (!legacyRecoveryDone) return Optional.empty();
        ManaBirthProfile created;
        if (existingPlayer) {
            double preservedBase = Double.isFinite(existingBase)
                    ? Math.clamp(existingBase, 0, ManaBirthProfile.MAX_LEGACY_MANA) : 100;
            int reserve = preservedBase == 0 ? 0 : Math.max(1, (int) Math.round(preservedBase));
            created = new ManaBirthProfile(reserve,
                    reserve == 0 ? ManaBirthTier.NO_MANA : ManaBirthTier.LEGACY, true, preservedBase);
        } else {
            created = distribution.roll(random);
        }
        profiles.put(playerId, created);
        setDirty();
        return Optional.of(created);
    }

    private void recoverLegacy(MinecraftServer server) {
        if (legacyRecoveryDone) return;
        var file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(LEGACY_DATA_ID + ".dat");
        try {
            CompoundTag root = Files.isRegularFile(file)
                    ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()) : new CompoundTag();
            recoverLegacy(root);
        } catch (IOException | RuntimeException error) {
            if (!legacyReadFailureLogged) {
                LOGGER.log(Level.WARNING, "Mana birth legacy data could not be read; new assignments wait for recovery", error);
                legacyReadFailureLogged = true;
            }
        }
    }

    void recoverLegacy(CompoundTag root) {
        if (legacyRecoveryDone) return;
        CompoundTag data = root.contains("data", Tag.TAG_COMPOUND) ? root.getCompound("data") : root;
        ListTag players = data.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag entry = players.getCompound(i);
            if (!entry.hasUUID("player")) continue;
            boolean noMana = "NO_MANA".equals(entry.getString("tier"));
            if (!noMana && !entry.contains("birthMana", Tag.TAG_INT)) continue;
            int mana = noMana ? 0 : Math.clamp(entry.getInt("birthMana"), 0, ManaBirthProfile.MAX_LEGACY_MANA);
            profiles.putIfAbsent(entry.getUUID("player"), new ManaBirthProfile(mana,
                    mana == 0 ? ManaBirthTier.NO_MANA : ManaBirthTier.LEGACY, true));
        }
        legacyRecoveryDone = true;
        setDirty();
    }

    public static ManaBirthProfiles load(CompoundTag root, HolderLookup.Provider provider) {
        ManaBirthProfiles store = new ManaBirthProfiles();
        store.legacyRecoveryDone = root.getBoolean("legacyRecoveryDone");
        ListTag players = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag entry = players.getCompound(i);
            if (!entry.hasUUID("player") || !entry.contains("birthMana", Tag.TAG_INT)) continue;
            int mana = Math.clamp(entry.getInt("birthMana"), 0, ManaBirthProfile.MAX_LEGACY_MANA);
            ManaBirthTier tier;
            try { tier = ManaBirthTier.valueOf(entry.getString("tier")); }
            catch (IllegalArgumentException ignored) { tier = ManaBirthTier.LEGACY; }
            if (mana == 0) tier = ManaBirthTier.NO_MANA;
            else if (tier == ManaBirthTier.NO_MANA) tier = ManaBirthTier.LEGACY;
            double base = entry.contains("baseMana", Tag.TAG_DOUBLE) ? entry.getDouble("baseMana") : mana;
            if (!Double.isFinite(base) || base < 0 || base > ManaBirthProfile.MAX_LEGACY_MANA
                    || (mana == 0) != (base == 0)) base = mana;
            store.profiles.put(entry.getUUID("player"), new ManaBirthProfile(mana, tier, entry.getBoolean("legacy"), base));
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        ListTag players = new ListTag();
        profiles.forEach((id, profile) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("player", id);
            entry.putInt("birthMana", profile.birthMana());
            entry.putString("tier", profile.tier().name());
            entry.putBoolean("legacy", profile.legacy());
            entry.putDouble("baseMana", profile.baseMana());
            players.add(entry);
        });
        root.put("players", players);
        root.putBoolean("legacyRecoveryDone", legacyRecoveryDone);
        root.putInt("formatVersion", 1);
        return root;
    }
}
