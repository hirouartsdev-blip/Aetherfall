package dev.aetherfall.lwe.beast;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.threat.ThreatBook;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Save das feras: {@code world/data/livingworld_beasts.dat}, separado do save principal (um problema aqui nunca
 * estraga a simulação). Se o arquivo não puder ser lido, o conteúdo original é regravado como estava e o módulo
 * começa vazio.
 */
public final class BeastSavedData extends SavedData {
    public static final String NAME = LivingWorld.MOD_ID + "_beasts";

    private final ThreatBook book;
    private final CompoundTag unreadable;

    private BeastSavedData(ThreatBook book, CompoundTag unreadable) {
        this.book = book;
        this.unreadable = unreadable;
    }

    public static Factory<BeastSavedData> factory() {
        return new Factory<>(() -> new BeastSavedData(new ThreatBook(), null), (tag, reg) -> load(tag));
    }

    static BeastSavedData load(CompoundTag tag) {
        Tag t = tag.get("beasts");
        if (t == null) return new BeastSavedData(new ThreatBook(), null);
        var r = ThreatBook.CODEC.parse(NbtOps.INSTANCE, t);
        if (r.error().isPresent()) {
            LivingWorld.LOG.error("Living World: save das feras ilegível ({}); começando vazio e mantendo o arquivo", r.error().get().message());
            return new BeastSavedData(new ThreatBook(), tag.copy());
        }
        return new BeastSavedData(r.getOrThrow(), null);
    }

    public ThreatBook book() { return book; }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (unreadable != null) return unreadable.copy();
        tag.put("beasts", ThreatBook.CODEC.encodeStart(NbtOps.INSTANCE, book).getOrThrow(IllegalStateException::new));
        return tag;
    }
}
