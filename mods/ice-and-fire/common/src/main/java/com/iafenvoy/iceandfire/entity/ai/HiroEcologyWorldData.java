package com.iafenvoy.iceandfire.entity.ai;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.LinkedHashMap;
import java.util.Map;

/** Rare-event cooldowns survive a restart and have bounded storage. */
public final class HiroEcologyWorldData extends PersistentState {
    private static final Type<HiroEcologyWorldData> TYPE = new Type<>(HiroEcologyWorldData::new, HiroEcologyWorldData::read, DataFixTypes.CHUNK);
    private static final int MAX_ENTRIES = 1024;
    private final Map<String, Long> cooldowns = new LinkedHashMap<>();

    public static HiroEcologyWorldData get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, "iceandfire_hiro_ecology");
    }

    public boolean ready(ServerWorld world, BlockPos pos, String kind) {
        Long time = this.cooldowns.get(key(pos, kind));
        return time == null || world.getTime() >= time;
    }

    public void coolDown(ServerWorld world, BlockPos pos, String kind, int ticks) {
        this.cooldowns.entrySet().removeIf(entry -> entry.getValue() <= world.getTime());
        if (this.cooldowns.size() >= MAX_ENTRIES) this.cooldowns.remove(this.cooldowns.keySet().iterator().next());
        this.cooldowns.put(key(pos, kind), world.getTime() + ticks);
        this.markDirty();
    }

    private static String key(BlockPos pos, String kind) {
        // A world budget uses a fixed cell; local raids cover larger 128-block neighborhoods.
        return kind + ":" + (pos.getX() >> 7) + ":" + (pos.getZ() >> 7);
    }

    private static HiroEcologyWorldData read(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        HiroEcologyWorldData data = new HiroEcologyWorldData();
        NbtList entries = tag.getList("Cooldowns", 10);
        for (int i = 0; i < Math.min(MAX_ENTRIES, entries.size()); i++) {
            NbtCompound entry = entries.getCompound(i);
            data.cooldowns.put(entry.getString("Key"), entry.getLong("Until"));
        }
        return data;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        NbtList entries = new NbtList();
        for (Map.Entry<String, Long> entry : this.cooldowns.entrySet()) {
            NbtCompound item = new NbtCompound();
            item.putString("Key", entry.getKey());
            item.putLong("Until", entry.getValue());
            entries.add(item);
        }
        tag.put("Cooldowns", entries);
        return tag;
    }
}
