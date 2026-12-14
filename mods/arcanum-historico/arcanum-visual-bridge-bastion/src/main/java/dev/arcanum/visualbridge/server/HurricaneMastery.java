package dev.arcanum.visualbridge.server;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One shared hurricane mastery per player, persisted in the world and retained on death. */
public final class HurricaneMastery extends SavedData {
    private static final Factory<HurricaneMastery> FACTORY = new Factory<>(HurricaneMastery::new, HurricaneMastery::load);
    private final Map<UUID, Progress> players = new HashMap<>();
    private static final class Progress {
        int experience;
        final Map<UUID, Long> creditedTargets = new LinkedHashMap<>();
    }
    public static HurricaneMastery get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "arcanum_hurricane_mastery");
    }
    public int experience(UUID player) { Progress p = players.get(player); return p == null ? 0 : p.experience; }
    public int level(UUID player) { return levelForExperience(experience(player)); }
    public static int threshold(int level) { return 5 * (Math.clamp(level, 1, 20) - 1) * Math.clamp(level, 1, 20); }
    public static int levelForExperience(int xp) {
        int level = 1; while (level < 20 && xp >= threshold(level + 1)) level++; return level;
    }
    public boolean credit(ServerPlayer player, UUID target, long now) {
        Progress p = players.computeIfAbsent(player.getUUID(), ignored -> new Progress());
        if (p.experience >= threshold(20)) return false;
        // Repeatedly tossing the same victim/body grants no experience for five minutes.
        p.creditedTargets.entrySet().removeIf(entry -> now - entry.getValue() >= 6000 || now < entry.getValue());
        if (p.creditedTargets.containsKey(target) || p.creditedTargets.size() >= 256) return false;
        p.creditedTargets.put(target, now); p.experience++; setDirty(); return true;
    }
    public void setLevel(UUID player, int level) {
        players.computeIfAbsent(player, ignored -> new Progress()).experience = threshold(level); setDirty();
    }
    public static HurricaneMastery load(CompoundTag root, HolderLookup.Provider provider) {
        HurricaneMastery data = new HurricaneMastery();
        ListTag list = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.hasUUID("player")) continue;
            Progress p = new Progress(); p.experience = Math.clamp(entry.getInt("experience"), 0, threshold(20));
            ListTag recent = entry.getList("recent", Tag.TAG_COMPOUND);
            for (int j = 0; j < Math.min(256, recent.size()); j++) {
                CompoundTag target = recent.getCompound(j);
                if (target.hasUUID("target")) p.creditedTargets.put(target.getUUID("target"), target.getLong("tick"));
            }
            data.players.put(entry.getUUID("player"), p);
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        players.forEach((id, p) -> {
            CompoundTag entry = new CompoundTag(); entry.putUUID("player", id); entry.putInt("experience", p.experience);
            ListTag recent = new ListTag(); p.creditedTargets.forEach((target, tick) -> {
                CompoundTag value = new CompoundTag(); value.putUUID("target", target); value.putLong("tick", tick); recent.add(value);
            });
            entry.put("recent", recent); list.add(entry);
        });
        root.put("players", list); return root;
    }
}
