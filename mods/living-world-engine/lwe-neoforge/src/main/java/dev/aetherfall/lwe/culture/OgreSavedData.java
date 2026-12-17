package dev.aetherfall.lwe.culture;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.culture.OgreBook;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * Save da cultura dos ogros: {@code world/data/livingworld_ogres.dat}, separado do save principal (um problema aqui
 * nunca estraga a simulação). Se o arquivo não puder ser lido, ele é regravado como estava e o livro começa vazio.
 */
public final class OgreSavedData extends SavedData {
    public static final String NAME = LivingWorld.MOD_ID + "_ogres";

    private final OgreBook book;
    @Nullable private final CompoundTag unreadable;

    private OgreSavedData(OgreBook book, @Nullable CompoundTag unreadable) {
        this.book = book;
        this.unreadable = unreadable;
    }

    public static Factory<OgreSavedData> factory() {
        return new Factory<>(() -> new OgreSavedData(new OgreBook(), null), OgreSavedData::load);
    }

    public static OgreSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), NAME);
    }

    public OgreBook book() { return book; }

    static OgreSavedData load(CompoundTag tag, HolderLookup.Provider lookup) {
        if (!tag.contains("book")) return new OgreSavedData(new OgreBook(), null);
        var r = OgreBook.CODEC.parse(NbtOps.INSTANCE, tag.get("book"));
        if (r.result().isPresent()) return new OgreSavedData(r.result().get(), null);
        LivingWorld.LOG.error("Living World: save dos ogros ilegível ({}); começando vazio e guardando o original", r.error().map(Object::toString).orElse("?"));
        return new OgreSavedData(new OgreBook(), tag.copy());
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        if (unreadable != null) return unreadable.copy();
        Tag t = OgreBook.CODEC.encodeStart(NbtOps.INSTANCE, book).result().orElse(new CompoundTag());
        tag.put("book", t);
        tag.putInt("version", 1);
        return tag;
    }
}
