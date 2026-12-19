package dev.aetherfall.lwe.goblin;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.goblin.PrankBook;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Save das travessuras: {@code world/data/livingworld_goblins.dat}, separado do save principal. Se não puder ser lido
 * (versão mais nova, arquivo estragado), o conteúdo é regravado como estava e as travessuras começam vazias.
 */
public final class GoblinSavedData extends SavedData {
    public static final String NAME = LivingWorld.MOD_ID + "_goblins";

    private final PrankBook book;
    private final CompoundTag unreadable;

    private GoblinSavedData(PrankBook book, CompoundTag unreadable) {
        this.book = book;
        this.unreadable = unreadable;
    }

    public static Factory<GoblinSavedData> factory() {
        return new Factory<>(() -> new GoblinSavedData(new PrankBook(), null), GoblinSavedData::load);
    }

    public static GoblinSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), NAME);
    }

    static GoblinSavedData load(CompoundTag tag, HolderLookup.Provider reg) {
        Tag t = tag.get("pranks");
        if (t == null) return new GoblinSavedData(new PrankBook(), null);
        var r = PrankBook.CODEC.parse(NbtOps.INSTANCE, t);
        if (r.error().isPresent()) {
            LivingWorld.LOG.error("Living World: não deu para ler {} ({}); as travessuras começam vazias e o arquivo fica como estava",
                    NAME, r.error().get().message());
            return new GoblinSavedData(new PrankBook(), tag.copy());
        }
        return new GoblinSavedData(r.getOrThrow(), null);
    }

    public PrankBook book() { return book; }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (unreadable != null) return unreadable.copy();
        tag.put("pranks", PrankBook.CODEC.encodeStart(NbtOps.INSTANCE, book).getOrThrow(IllegalStateException::new));
        return tag;
    }

    /** Sempre grava (o estado muda a cada passo da festa e as pistas chegam o tempo todo). */
    @Override
    public boolean isDirty() {
        return true;
    }
}
