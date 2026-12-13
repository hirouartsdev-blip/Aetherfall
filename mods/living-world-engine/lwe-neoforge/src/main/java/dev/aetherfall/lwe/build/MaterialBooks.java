package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.life.RecipeReader;
import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Descobre como obter cada material de construção a partir do que a aldeia coleta ou produz:
 * tábua ← tronco; escada ← tábua; vidro ← areia (fornalha); lanterna ← pepitas ← ferro ← minério...
 *
 * <p>Busca para trás, a partir de cada material pedido, nas receitas do jogo (bancada, fornalha e
 * cortador de pedra), até no máximo {@link #MAX_DEPTH} passos. Escolhe uma receita por item: a que
 * usa menos passos, preferindo bancada e cortador. O que não tem caminho fica como "faltando".
 */
public final class MaterialBooks {
    static final int MAX_DEPTH = 6;
    static final Set<String> MATERIAL_STATIONS = Set.of("crafting_table", "stonecutter", "furnace");
    /** "Estação" de quem só precisa de uma ferramenta na mão (descascar tronco com machado). */
    public static final Key HAND = Key.lwe("hand");

    public record Result(Map<Key, CookRecipe> recipes, Set<Key> unobtainable) {}

    private final Map<Key, List<CookRecipe>> byOutput = new HashMap<>();
    private final Set<Key> base;
    private final Map<Key, Integer> cost = new HashMap<>();   // passos até o item (memo); MAX = impossível
    private final Map<Key, CookRecipe> chosen = new LinkedHashMap<>();
    private final Set<Key> visiting = new HashSet<>();

    MaterialBooks(Collection<CookRecipe> recipes, Set<Key> base) {
        for (CookRecipe r : recipes) {
            boolean ok = r.station().equals(HAND) || (MATERIAL_STATIONS.contains(r.station().path()) && r.station().namespace().equals("minecraft"));
            if (!ok) continue;
            byOutput.computeIfAbsent(r.output(), k -> new ArrayList<>()).add(r);
        }
        this.base = Set.copyOf(base);
    }

    /**
     * @param needed  materiais pedidos pelas construções
     * @param base    o que a aldeia obtém sem receita (coleta, lavoura, animais)
     */
    public static Result resolve(Set<Key> needed, Set<Key> base, RecipeManager recipes, HolderLookup.Provider registries) {
        List<CookRecipe> all = new ArrayList<>();
        for (RecipeHolder<?> h : recipes.getRecipes()) {
            CookRecipe r = RecipeReader.convert(h, registries);
            if (r != null) all.add(r);
        }
        all.addAll(strippingRecipes());
        return resolve(needed, base, all);
    }

    /** Tronco descascado: não tem receita, sai do tronco com um machado (mapa do próprio jogo e do NeoForge). */
    static List<CookRecipe> strippingRecipes() {
        List<CookRecipe> out = new ArrayList<>();
        for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            var stripped = net.minecraft.world.item.AxeItem.getAxeStrippingState(block.defaultBlockState());
            if (stripped == null) continue;
            var from = block.asItem();
            var to = stripped.getBlock().asItem();
            if (from == net.minecraft.world.item.Items.AIR || to == net.minecraft.world.item.Items.AIR) continue;
            Key in = dev.aetherfall.lwe.life.ItemCatalogs.key(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(from));
            Key outKey = dev.aetherfall.lwe.life.ItemCatalogs.key(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(to));
            out.add(new CookRecipe(Key.lwe("strip/" + in.path()), List.of(new CookRecipe.Ingredient(List.of(in), 1)), outKey, 1, HAND));
        }
        return out;
    }

    static Result resolve(Set<Key> needed, Set<Key> base, Collection<CookRecipe> recipes) {
        MaterialBooks m = new MaterialBooks(recipes, base);
        Set<Key> missing = new HashSet<>();
        for (Key k : needed) if (m.steps(k, 0) >= Integer.MAX_VALUE / 2) missing.add(k);
        return new Result(m.chosen, missing);
    }

    /** Passos de receita até obter {@code item}; enorme se não houver caminho. */
    private int steps(Key item, int depth) {
        if (base.contains(item)) return 0;
        Integer memo = cost.get(item);
        if (memo != null) return memo;
        if (depth >= MAX_DEPTH || !visiting.add(item)) return Integer.MAX_VALUE / 2;
        int best = Integer.MAX_VALUE / 2;
        CookRecipe bestRecipe = null;
        List<CookRecipe> options = new ArrayList<>(byOutput.getOrDefault(item, List.of()));
        // Empate: a receita do próprio jogo antes da de outro mod (a tábua do Dense Trees sai só do tronco "denso"
        // dele, que quase nunca existe perto da vila; em ordem alfabética ela vinha primeiro e travava toda casa).
        options.sort(Comparator.comparingInt((CookRecipe r) -> r.station().path().equals("furnace") ? 1 : 0)
                .thenComparingInt(r -> r.id().namespace().equals("minecraft") ? 0 : 1)
                .thenComparing(r -> r.id().toString()));
        for (CookRecipe r : options) {
            int total = 1;
            for (CookRecipe.Ingredient in : r.inputs()) {
                int cheapest = Integer.MAX_VALUE / 2;
                for (Key opt : in.options()) cheapest = Math.min(cheapest, steps(opt, depth + 1));
                total = Math.max(total, cheapest + 1);
                if (total >= best) break;
            }
            if (total < best) {
                best = total;
                bestRecipe = r;
            }
        }
        visiting.remove(item);
        // Só memoriza resultado definitivo: "impossível" achado no meio de um ciclo pode mudar por outro caminho.
        if (bestRecipe != null || depth == 0) cost.put(item, best);
        if (bestRecipe != null) {
            chosen.put(item, bestRecipe);
            // garante que os ingredientes escolhidos também tenham receita registrada
            for (CookRecipe.Ingredient in : bestRecipe.inputs()) {
                in.options().stream().min(Comparator.comparingInt(o -> steps(o, depth + 1))).ifPresent(o -> steps(o, depth + 1));
            }
        }
        return best;
    }
}
