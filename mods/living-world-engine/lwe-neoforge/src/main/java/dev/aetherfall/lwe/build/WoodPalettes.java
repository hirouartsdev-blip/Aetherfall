package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Troca o carvalho das plantas pela madeira da região: tábua de carvalho vira tábua de abeto, escada de
 * carvalho vira escada de abeto... Vale para madeira de outros mods que siga o nome do jogo
 * ({@code biomesoplenty:fir_log} → {@code biomesoplenty:fir_planks}, {@code fir_stairs}...).
 *
 * <p>Só entra o que existe no registro do jogo. O que não existe com aquela madeira (ou que a aldeia não
 * sabe fazer) continua de carvalho.
 */
public final class WoodPalettes {
    private static final String OAK = "oak_";
    private static final String STRIPPED_OAK = "stripped_oak_";

    /** Madeira → (bloco de carvalho → bloco dessa madeira). Montado sob demanda. */
    private final Map<Key, Map<Block, Block>> blocks = new HashMap<>();
    private final Map<Key, Map<Key, Key>> items;

    public WoodPalettes(Map<Key, Map<Key, Key>> items) {
        this.items = Map.copyOf(items);
    }

    /** Nome da madeira de um tronco: {@code minecraft:spruce_log} → minecraft + spruce. */
    static Optional<String[]> woodName(ResourceLocation log) {
        String p = log.getPath();
        for (String suffix : new String[] {"_log", "_stem"}) {
            if (p.endsWith(suffix) && !p.startsWith("stripped_")) return Optional.of(new String[] {log.getNamespace(), p.substring(0, p.length() - suffix.length())});
        }
        return Optional.empty();
    }

    /** O equivalente de um id de carvalho do jogo nesta madeira (sem conferir se existe). */
    static Optional<ResourceLocation> swapId(ResourceLocation oak, String ns, String wood) {
        if (!oak.getNamespace().equals("minecraft")) return Optional.empty();
        String p = oak.getPath();
        String out;
        if (p.startsWith(STRIPPED_OAK)) out = "stripped_" + wood + "_" + p.substring(STRIPPED_OAK.length());
        else if (p.startsWith(OAK)) out = wood + "_" + p.substring(OAK.length());
        else return Optional.empty();
        return Optional.of(ResourceLocation.fromNamespaceAndPath(ns, out));
    }

    /** Tenta o nome direto e, para madeira do Nether, tronco→caule e madeira→hifas. */
    private static <T> Optional<ResourceLocation> existing(ResourceLocation id, java.util.function.Predicate<ResourceLocation> exists) {
        if (exists.test(id)) return Optional.of(id);
        String p = id.getPath();
        String alt = p.endsWith("_log") ? p.substring(0, p.length() - 4) + "_stem"
                : p.endsWith("_wood") ? p.substring(0, p.length() - 5) + "_hyphae" : null;
        if (alt == null) return Optional.empty();
        ResourceLocation a = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), alt);
        return exists.test(a) ? Optional.of(a) : Optional.empty();
    }

    /**
     * Para cada tronco, o que cada material de carvalho vira. Só itens que existem; a conferência de
     * receita é feita depois por quem chama.
     */
    public static Map<Key, Map<Key, Key>> itemCandidates(Set<Key> materials, Set<Key> logs) {
        Map<Key, Map<Key, Key>> out = new LinkedHashMap<>();
        for (Key log : logs) {
            ResourceLocation logId = ItemCatalogs.id(log);
            if (logId.equals(ResourceLocation.withDefaultNamespace("oak_log"))) continue;
            Optional<String[]> name = woodName(logId);
            if (name.isEmpty()) continue;
            Map<Key, Key> pal = new LinkedHashMap<>();
            for (Key m : materials) {
                swapId(ItemCatalogs.id(m), name.get()[0], name.get()[1])
                        .flatMap(id -> existing(id, BuiltInRegistries.ITEM::containsKey))
                        .ifPresent(id -> pal.put(m, ItemCatalogs.key(id)));
            }
            if (!pal.isEmpty()) out.put(log, pal);
        }
        return out;
    }

    public Map<Key, Map<Key, Key>> items() { return items; }

    /** O bloco que a obra põe no lugar de {@code st}, com a madeira da obra. */
    public BlockState swap(BlockState st, Optional<Key> wood) {
        if (wood.isEmpty()) return st;
        Block to = blocksFor(wood.get()).get(st.getBlock());
        return to == null ? st : copy(st, to);
    }

    private Map<Block, Block> blocksFor(Key wood) {
        return blocks.computeIfAbsent(wood, w -> {
            Map<Key, Key> pal = items.getOrDefault(w, Map.of());
            Map<Block, Block> out = new HashMap<>();
            Optional<String[]> name = woodName(ItemCatalogs.id(w));
            if (pal.isEmpty() || name.isEmpty()) return out;
            java.util.Set<Key> allowed = new java.util.HashSet<>(pal.values());
            for (Block b : BuiltInRegistries.BLOCK) {
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
                Optional<ResourceLocation> target = swapId(id, name.get()[0], name.get()[1])
                        .flatMap(t -> existing(t, BuiltInRegistries.BLOCK::containsKey));
                if (target.isEmpty()) continue;
                Block tb = BuiltInRegistries.BLOCK.get(target.get());
                Item ti = tb.asItem();
                // Só troca o bloco se o item dele estiver na paleta (a aldeia sabe fazer) ou se o bloco não tem item.
                if (ti != Items.AIR && !allowed.contains(ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(ti)))) continue;
                out.put(b, tb);
            }
            return out;
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static BlockState copy(BlockState from, Block to) {
        BlockState out = to.defaultBlockState();
        for (Property<?> p : from.getProperties()) {
            Property target = to.getStateDefinition().getProperty(p.getName());
            if (target == null) continue;
            Comparable v = from.getValue(p);
            if (target.getPossibleValues().contains(v)) out = out.setValue(target, v);
        }
        return out;
    }
}
