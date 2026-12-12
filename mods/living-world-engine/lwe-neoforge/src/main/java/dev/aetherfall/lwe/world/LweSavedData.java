package dev.aetherfall.lwe.world;

import com.mojang.serialization.DataResult;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.world.WorldData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * O save da simulação: {@code world/data/livingworld.dat}.
 *
 * <p>Proteções (regra 22, não comprometer saves):
 * <ul>
 *   <li>Gravação atômica: escreve num arquivo temporário e só então substitui o anterior,
 *       guardando a versão anterior em {@code livingworld.dat.bak}.</li>
 *   <li>Se o arquivo não puder ser lido (corrompido ou de versão mais nova do mod), a simulação
 *       fica desligada e o conteúdo original é regravado exatamente como estava. Nada é perdido.</li>
 * </ul>
 */
public final class LweSavedData extends SavedData {
    public static final String NAME = LivingWorld.MOD_ID;

    private final WorldData data;
    private final CompoundTag unreadable;
    private final String loadError;
    private long lastSaveNanos;
    private long lastSaveBytes;

    private LweSavedData(WorldData data, CompoundTag unreadable, String loadError) {
        this.data = data;
        this.unreadable = unreadable;
        this.loadError = loadError;
    }

    public static Factory<LweSavedData> factory(long seed) {
        return new Factory<>(() -> new LweSavedData(WorldData.fresh(seed), null, null), (tag, registries) -> load(tag, seed));
    }

    public static LweSavedData load(CompoundTag tag, long seed) {
        Tag world = tag.get("world");
        if (world == null) return new LweSavedData(WorldData.fresh(seed), null, null);
        DataResult<WorldData> result = WorldData.CODEC.parse(NbtOps.INSTANCE, world);
        if (result.error().isPresent()) {
            String msg = result.error().get().message();
            LivingWorld.LOG.error("Não foi possível ler o save do Living World ({}). A simulação fica DESLIGADA "
                    + "e o arquivo será mantido intacto até o problema ser resolvido.", msg);
            return new LweSavedData(null, tag.copy(), msg);
        }
        return new LweSavedData(result.getOrThrow(), null, null);
    }

    /** Dados da simulação; vazio se o save não pôde ser lido. */
    public java.util.Optional<WorldData> data() {
        return java.util.Optional.ofNullable(data);
    }

    public java.util.Optional<String> loadError() {
        return java.util.Optional.ofNullable(loadError);
    }

    public long lastSaveNanos() { return lastSaveNanos; }
    public long lastSaveBytes() { return lastSaveBytes; }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (unreadable != null) {
            return unreadable.copy();
        }
        long t0 = System.nanoTime();
        tag.put("world", WorldData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow(IllegalStateException::new));
        lastSaveNanos = System.nanoTime() - t0;
        return tag;
    }

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (!isDirty()) return;
        CompoundTag root = new CompoundTag();
        root.put("data", save(new CompoundTag(), registries));
        NbtUtils.addCurrentDataVersion(root);
        Path target = file.toPath();
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Path bak = target.resolveSibling(target.getFileName() + ".bak");
        try {
            NbtIo.writeCompressed(root, tmp);
            lastSaveBytes = Files.size(tmp);
            if (Files.exists(target)) Files.copy(target, bak, StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            setDirty(false);
        } catch (IOException e) {
            LivingWorld.LOG.error("Falha ao gravar {}; o arquivo anterior foi mantido", target, e);
        }
    }
}
