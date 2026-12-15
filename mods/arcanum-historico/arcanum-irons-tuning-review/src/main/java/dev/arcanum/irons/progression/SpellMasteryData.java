package dev.arcanum.irons.progression;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Saved once per world, independent of replacement player entities and dimensions. */
public final class SpellMasteryData extends SavedData {
    public static final String STORAGE_ID = "arcanum_visual_bridge_spell_mastery";
    private static final Factory<SpellMasteryData> FACTORY =
            new Factory<>(SpellMasteryData::new, SpellMasteryData::load);
    private final CastUseLedger ledger = new CastUseLedger();

    private SpellMasteryData() { }

    public static SpellMasteryData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, STORAGE_ID);
    }

    boolean record(UUID playerId, UUID castId, ResourceLocation spellId,
                   ResourceLocation schoolId, int actualManaCost) {
        boolean accepted = ledger.record(playerId, castId, spellId.toString(), schoolId.toString(), actualManaCost);
        if (accepted) setDirty();
        return accepted;
    }

    CastUseLedger.Usage spell(UUID playerId, ResourceLocation spellId) {
        return ledger.spell(playerId, spellId.toString());
    }

    CastUseLedger.Usage school(UUID playerId, ResourceLocation schoolId) {
        return ledger.school(playerId, schoolId.toString());
    }

    static SpellMasteryData load(CompoundTag root, HolderLookup.Provider lookup) {
        SpellMasteryData data = new SpellMasteryData();
        ListTag players = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size(); i++) {
            CompoundTag entry = players.getCompound(i);
            if (!entry.hasUUID("player")) continue;
            var recent = new ArrayList<UUID>();
            ListTag casts = entry.getList("recentCasts", Tag.TAG_COMPOUND);
            for (int j = Math.max(0, casts.size() - CastUseLedger.RECENT_CAST_LIMIT); j < casts.size(); j++) {
                CompoundTag cast = casts.getCompound(j);
                if (cast.hasUUID("cast")) recent.add(cast.getUUID("cast"));
            }
            data.ledger.restore(entry.getUUID("player"), readUsages(entry, "spells"),
                    readUsages(entry, "schools"), recent);
        }
        return data;
    }

    private static Map<String, CastUseLedger.Usage> readUsages(CompoundTag parent, String key) {
        Map<String, CastUseLedger.Usage> result = new LinkedHashMap<>();
        ListTag entries = parent.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("id"));
            if (id == null) continue;
            long uses = Math.max(0, entry.getLong("uses"));
            long paid = Math.clamp(entry.getLong("paidUses"), 0, uses);
            long mana = Math.max(0, entry.getLong("manaSpent"));
            result.put(id.toString(), new CastUseLedger.Usage(uses, paid, mana));
        }
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider lookup) {
        ListTag players = new ListTag();
        ledger.players().forEach((id, usage) -> {
            CompoundTag player = new CompoundTag();
            player.putUUID("player", id);
            player.put("spells", writeUsages(usage.spells));
            player.put("schools", writeUsages(usage.schools));
            ListTag recent = new ListTag();
            usage.recentCasts.forEach(castId -> {
                CompoundTag cast = new CompoundTag();
                cast.putUUID("cast", castId);
                recent.add(cast);
            });
            player.put("recentCasts", recent);
            players.add(player);
        });
        root.putInt("schema", 1);
        root.put("players", players);
        return root;
    }

    private static ListTag writeUsages(Map<String, CastUseLedger.Usage> usages) {
        ListTag entries = new ListTag();
        usages.forEach((id, usage) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id);
            entry.putLong("uses", usage.successfulUses());
            entry.putLong("paidUses", usage.paidUses());
            entry.putLong("manaSpent", usage.manaSpent());
            entries.add(entry);
        });
        return entries;
    }
}
