package dev.arcanum.visualbridge.progression;

import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** World/UUID storage survives player replacement, dimensions and addon updates. */
public final class ManaOrigins extends SavedData {
    private static final Factory<ManaOrigins> FACTORY = new Factory<>(ManaOrigins::new, ManaOrigins::load);
    private final Map<UUID, ManaOrigin> players = new HashMap<>();
    public static ManaOrigins get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "arcanum_mana_origins");
    }
    public ManaOrigin find(UUID player) { return players.get(player); }
    public ManaOrigin ensure(UUID player) {
        ManaOrigin existing = players.get(player);
        if (existing != null) return existing;
        ManaOrigin origin = ManaOrigin.roll(java.util.concurrent.ThreadLocalRandom.current(),
                Math.max(1, com.hollingsworth.arsnouveau.setup.config.ServerConfig.INIT_MAX_MANA.get()),
                ManaConfig.NO_MANA_CHANCE.get(), ManaConfig.ABOVE_CHANCE.get(), ManaConfig.HIGH_CHANCE.get(),
                ManaConfig.GOD_CHANCE.get(), ManaConfig.TAIL_STRENGTH.get());
        set(player, origin); return origin;
    }
    public void set(UUID player, ManaOrigin origin) { players.put(player, origin); setDirty(); }
    public void reset(UUID player) { players.remove(player); setDirty(); }
    public static ManaOrigins load(CompoundTag root, HolderLookup.Provider provider) {
        ManaOrigins data = new ManaOrigins();
        ListTag entries = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID("player")) continue;
            int mana = Math.clamp(entry.getInt("birthMana"), 0, ManaOrigin.MAX_SAFE_MANA);
            ManaTier tier;
            try { tier = ManaTier.valueOf(entry.getString("tier")); }
            catch (IllegalArgumentException ignored) { tier = mana == 0 ? ManaTier.NO_MANA : ManaTier.NORMAL; }
            if (tier == ManaTier.NO_MANA) mana = 0;
            if (mana == 0) tier = ManaTier.NO_MANA;
            Element affinity;
            try { affinity = Element.valueOf(entry.getString("affinity")); }
            catch (IllegalArgumentException ignored) { affinity = Element.ARCANE; }
            data.players.put(entry.getUUID("player"), new ManaOrigin(mana, entry.getInt("color") & 0xFFFFFF,
                    affinity, tier != ManaTier.NO_MANA && (!entry.contains("visible") || entry.getBoolean("visible")), tier));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        ListTag entries = new ListTag();
        players.forEach((id, origin) -> {
            CompoundTag entry = new CompoundTag(); entry.putUUID("player", id); entry.putInt("birthMana", origin.birthMana());
            entry.putInt("color", origin.color()); entry.putString("affinity", origin.affinity().name());
            entry.putBoolean("visible", origin.spiritVisible()); entry.putString("tier", origin.tier().name()); entries.add(entry);
        });
        root.put("schema", net.minecraft.nbt.IntTag.valueOf(2)); root.put("players", entries); return root;
    }
}
