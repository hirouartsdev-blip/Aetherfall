package dev.aetherfall.lwe.compat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Compatibilidade opcional com o Dynamic Trees (e os addons dele: dtbop, dtquark, dtterralith...).
 *
 * <p>Não usa nenhuma classe do Dynamic Trees: lê só o que ele publica como dados. Cada árvore é
 * feita de galhos {@code <mod>:<família>_branch}, e cada família tem um arquivo
 * {@code trees/<mod>/families/<família>.json} dentro do jar do mod, com o campo {@code primitive_log}
 * dizendo qual tronco comum aquela árvore dá quando é derrubada. Assim o levantamento da região
 * conta os galhos como "árvore que dá tal tronco". Sem o Dynamic Trees instalado, nada muda.
 */
public final class DynamicTreesCompat {
    public static final String MOD_ID = "dynamictrees";
    private static final TagKey<Block> BRANCHES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(MOD_ID, "branches"));

    private DynamicTreesCompat() {}

    public static boolean present() {
        return ModList.get() != null && ModList.get().isLoaded(MOD_ID);
    }

    /**
     * Para cada tronco comum, os galhos do Dynamic Trees que dão esse tronco.
     * Ex.: {@code minecraft:oak_log -> [dynamictrees:oak_branch]}. Vazio sem o Dynamic Trees.
     */
    public static Map<ResourceLocation, Set<ResourceLocation>> branchesByLog() {
        if (!present()) return Map.of();
        Set<ResourceLocation> branches = new LinkedHashSet<>();
        BuiltInRegistries.BLOCK.getTag(BRANCHES).ifPresent(set -> set.forEach(h -> h.unwrapKey().ifPresent(k -> branches.add(k.location()))));
        // Addon que esquece a tag: o galho ainda tem nome <família>_branch e arquivo de família.
        for (ResourceLocation id : BuiltInRegistries.BLOCK.keySet()) {
            if (id.getPath().endsWith("_branch") && familyFile(id).isPresent()) branches.add(id);
        }
        Map<ResourceLocation, Set<ResourceLocation>> out = new TreeMap<>();
        int unknown = 0;
        for (ResourceLocation branch : branches) {
            Optional<ResourceLocation> log = logOf(branch);
            if (log.isEmpty()) { unknown++; continue; }
            out.computeIfAbsent(log.get(), k -> new LinkedHashSet<>()).add(branch);
        }
        LivingWorld.LOG.info("Living World: Dynamic Trees — {} tipos de galho ligados a {} troncos ({} sem tronco conhecido)",
                branches.size() - unknown, out.size(), unknown);
        return out;
    }

    /** O tronco comum que um galho dá; vazio se for galho descascado ou sem família conhecida. */
    public static Optional<ResourceLocation> logOf(ResourceLocation branch) {
        String path = branch.getPath();
        if (!path.endsWith("_branch") || path.startsWith("stripped_")) return Optional.empty();
        Optional<ResourceLocation> fromFile = familyFile(branch).flatMap(DynamicTreesCompat::primitiveLog);
        if (fromFile.isPresent() && BuiltInRegistries.ITEM.containsKey(fromFile.get())) return fromFile;
        // Sem arquivo: tenta <mod>:<família>_log e depois minecraft:<família>_log.
        String family = path.substring(0, path.length() - "_branch".length());
        for (ResourceLocation guess : new ResourceLocation[] {
                ResourceLocation.fromNamespaceAndPath(branch.getNamespace(), family + "_log"),
                ResourceLocation.withDefaultNamespace(family + "_log")}) {
            if (BuiltInRegistries.ITEM.containsKey(guess)) return Optional.of(guess);
        }
        return Optional.empty();
    }

    /**
     * A muda que replanta a árvore de um galho: {@code <mod>:<família>_sapling}, ou a da espécie comum
     * da família ({@code common_species}), ou a muda vanilla da família. Vazio se nenhuma existir.
     */
    public static Optional<ResourceLocation> saplingOf(ResourceLocation branch) {
        String path = branch.getPath();
        if (!path.endsWith("_branch")) return Optional.empty();
        String family = path.substring(0, path.length() - "_branch".length());
        java.util.List<ResourceLocation> guesses = new java.util.ArrayList<>();
        guesses.add(ResourceLocation.fromNamespaceAndPath(branch.getNamespace(), family + "_sapling"));
        familyFile(branch).flatMap(f -> field(f, "common_species")).ifPresent(sp ->
                guesses.add(sp.contains(":") ? ResourceLocation.parse(sp + "_sapling")
                        : ResourceLocation.fromNamespaceAndPath(branch.getNamespace(), sp + "_sapling")));
        guesses.add(ResourceLocation.withDefaultNamespace(family + "_sapling"));
        for (ResourceLocation g : guesses) if (BuiltInRegistries.BLOCK.containsKey(g)) return Optional.of(g);
        return Optional.empty();
    }

    private static Optional<String> field(Path file, String name) {
        try (Reader r = Files.newBufferedReader(file)) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            return o.has(name) ? Optional.of(o.get(name).getAsString()) : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** {@code primitive_log} do arquivo de família; sem prefixo de mod quer dizer minecraft. */
    static Optional<ResourceLocation> primitiveLog(Path file) {
        try (Reader r = Files.newBufferedReader(file)) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            if (!o.has("primitive_log")) return Optional.empty();
            return Optional.ofNullable(ResourceLocation.tryParse(o.get("primitive_log").getAsString()));
        } catch (Exception e) {
            LivingWorld.LOG.warn("Living World: arquivo de família do Dynamic Trees ilegível: {} ({})", file, e.toString());
            return Optional.empty();
        }
    }

    private static final Map<ResourceLocation, Optional<Path>> FILES = new LinkedHashMap<>();

    private static synchronized Optional<Path> familyFile(ResourceLocation branch) {
        return FILES.computeIfAbsent(branch, b -> {
            String path = b.getPath();
            if (!path.endsWith("_branch")) return Optional.empty();
            String family = path.substring(0, path.length() - "_branch".length()) + ".json";
            for (IModFileInfo info : ModList.get().getModFiles()) {
                Path p = info.getFile().findResource("trees", b.getNamespace(), "families", family);
                if (Files.exists(p)) return Optional.of(p);
            }
            return Optional.empty();
        });
    }
}
