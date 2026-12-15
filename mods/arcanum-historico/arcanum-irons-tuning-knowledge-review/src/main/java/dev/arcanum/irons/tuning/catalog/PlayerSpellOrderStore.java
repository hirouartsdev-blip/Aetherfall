package dev.arcanum.irons.tuning.catalog;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Player-owned logical order. This storage never grants a spell or rewrites physical book slots. */
public final class PlayerSpellOrderStore extends SavedData {
    public static final String DATA_ID = "arcanum_player_spell_order";
    public static final int VERSION = 1;
    public static final int MAX_SPELLS = CatalogWire.MAX_ENTRIES;
    private static final Factory<PlayerSpellOrderStore> FACTORY =
            new Factory<>(PlayerSpellOrderStore::new, PlayerSpellOrderStore::load);
    private static final Order EMPTY = new Order(0L, List.of());

    public record Order(long revision, List<ResourceLocation> spellIds) {
        public Order {
            if (revision < 0 || spellIds.size() > MAX_SPELLS) throw new IllegalArgumentException("Invalid spell order");
            spellIds = List.copyOf(spellIds);
        }
    }
    public enum MoveStatus { SAVED, NO_CHANGE, STALE, OVERFLOW, INVALID, UNSUPPORTED_SCHEMA }
    public record MoveResult(MoveStatus status, Order order) {}

    private final Map<UUID, Order> players = new HashMap<>();
    private final Map<UUID, CompoundTag> oversizedOrders = new HashMap<>();
    private CompoundTag unsupportedRoot;

    public static PlayerSpellOrderStore get(MinecraftServer server) {
        return Objects.requireNonNull(server, "server").overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public Order snapshot(UUID playerId) {
        return players.getOrDefault(Objects.requireNonNull(playerId, "playerId"), EMPTY);
    }

    /** Unknown persisted identifiers remain stored, but are absent from the current catalog view. */
    public List<ResourceLocation> orderedCatalog(UUID playerId, Collection<ResourceLocation> catalogIds) {
        Set<ResourceLocation> remaining = new LinkedHashSet<>(catalogIds);
        if (remaining.size() > MAX_SPELLS) throw new IllegalArgumentException("Catalog exceeds spell order bound");
        List<ResourceLocation> result = new ArrayList<>(remaining.size());
        for (ResourceLocation id : snapshot(playerId).spellIds()) {
            if (remaining.remove(id)) result.add(id);
        }
        remaining.stream().sorted((left, right) -> left.toString().compareTo(right.toString())).forEach(result::add);
        return List.copyOf(result);
    }

    /** Compare-and-set by the complete player order revision; before=null moves to the end. */
    public MoveResult move(UUID playerId, long expectedRevision, ResourceLocation spellId,
                           ResourceLocation beforeSpellId, Collection<ResourceLocation> catalogIds) {
        Order current = snapshot(playerId);
        if (unsupportedRoot != null) return new MoveResult(MoveStatus.UNSUPPORTED_SCHEMA, current);
        if (oversizedOrders.containsKey(playerId)) return new MoveResult(MoveStatus.OVERFLOW, current);
        if (expectedRevision != current.revision()) return new MoveResult(MoveStatus.STALE, current);
        Set<ResourceLocation> known = new LinkedHashSet<>(catalogIds);
        if (spellId == null || !known.contains(spellId) || (beforeSpellId != null && !known.contains(beforeSpellId)))
            return new MoveResult(MoveStatus.INVALID, current);
        if (known.size() > MAX_SPELLS) return new MoveResult(MoveStatus.OVERFLOW, current);

        // Append newly visible IDs deterministically, retaining unavailable/unknown historical IDs.
        List<ResourceLocation> complete = new ArrayList<>(current.spellIds());
        Set<ResourceLocation> missing = new LinkedHashSet<>(known);
        missing.removeAll(complete);
        missing.stream().sorted((left, right) -> left.toString().compareTo(right.toString())).forEach(complete::add);
        if (complete.size() > MAX_SPELLS) return new MoveResult(MoveStatus.OVERFLOW, current);
        if (!spellId.equals(beforeSpellId)) {
            complete.remove(spellId);
            int index = beforeSpellId == null ? complete.size() : complete.indexOf(beforeSpellId);
            if (index < 0) return new MoveResult(MoveStatus.INVALID, current);
            complete.add(index, spellId);
        }
        if (complete.equals(current.spellIds())) return new MoveResult(MoveStatus.NO_CHANGE, current);
        if (current.revision() == Long.MAX_VALUE) return new MoveResult(MoveStatus.OVERFLOW, current);
        Order changed = new Order(current.revision() + 1L, complete);
        players.put(playerId, changed);
        setDirty();
        return new MoveResult(MoveStatus.SAVED, changed);
    }

    public static PlayerSpellOrderStore load(CompoundTag root, HolderLookup.Provider provider) {
        PlayerSpellOrderStore store = new PlayerSpellOrderStore();
        int version = root.contains("version", Tag.TAG_INT) ? root.getInt("version") : VERSION;
        if (version != VERSION) {
            store.unsupportedRoot = root.copy();
            return store;
        }
        ListTag records = root.getList("players", Tag.TAG_COMPOUND);
        for (int index = 0; index < records.size(); index++) {
            CompoundTag record = records.getCompound(index);
            if (!record.hasUUID("player")) continue;
            UUID playerId = record.getUUID("player");
            if (store.players.containsKey(playerId) || store.oversizedOrders.containsKey(playerId)) continue;
            long revision = record.getLong("revision");
            if (revision < 0) continue;
            ListTag encoded = record.getList("spells", Tag.TAG_STRING);
            Set<ResourceLocation> ids = new LinkedHashSet<>();
            boolean overflow = false;
            for (int entry = 0; entry < encoded.size(); entry++) {
                String value = encoded.getString(entry);
                if (value.length() > CatalogWire.MAX_ID_LENGTH) continue;
                ResourceLocation id = ResourceLocation.tryParse(value);
                if (id == null || PlayerCatalogEntry.NO_SELECTION.equals(id)) continue;
                ids.add(id);
                if (ids.size() > MAX_SPELLS) { overflow = true; break; }
            }
            // An oversized order is not silently truncated into a different authoritative order.
            if (overflow) store.oversizedOrders.put(playerId, record.copy());
            else store.players.put(playerId, new Order(revision, new ArrayList<>(ids)));
        }
        return store;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        if (unsupportedRoot != null) return unsupportedRoot.copy();
        root.putInt("version", VERSION);
        ListTag records = new ListTag();
        players.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(pair -> {
            CompoundTag record = new CompoundTag();
            record.putUUID("player", pair.getKey());
            record.putLong("revision", pair.getValue().revision());
            ListTag ids = new ListTag();
            for (ResourceLocation id : pair.getValue().spellIds()) ids.add(StringTag.valueOf(id.toString()));
            record.put("spells", ids);
            records.add(record);
        });
        oversizedOrders.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(pair -> records.add(pair.getValue().copy()));
        root.put("players", records);
        return root;
    }
}
