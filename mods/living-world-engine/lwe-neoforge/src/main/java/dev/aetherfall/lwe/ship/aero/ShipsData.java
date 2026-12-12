package dev.aetherfall.lwe.ship.aero;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** Naves conhecidas pelo mod, salvas com o mundo (arquivo {@code data/livingworld_ships.dat}). */
public final class ShipsData extends SavedData {
    public static final String NAME = "livingworld_ships";
    public static final int VERSION = 1;

    final List<AeroShip> ships = new ArrayList<>();
    int nextId = 1;

    public static Factory<ShipsData> factory() {
        return new Factory<>(ShipsData::new, ShipsData::load, null);
    }

    static ShipsData load(CompoundTag tag, HolderLookup.Provider registries) {
        ShipsData d = new ShipsData();
        d.nextId = Math.max(1, tag.getInt("next_id"));
        for (Tag t : tag.getList("ships", Tag.TAG_COMPOUND)) d.ships.add(AeroShip.load((CompoundTag) t));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("version", VERSION);
        tag.putInt("next_id", nextId);
        ListTag l = new ListTag();
        for (AeroShip s : ships) l.add(s.save());
        tag.put("ships", l);
        return tag;
    }
}
