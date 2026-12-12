package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.life.RecipeReader;
import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Acha, nas receitas reais do jogo, um caminho do que a aldeia obtém sem receita (coleta, lavoura,
 * criação) até cada material de construção. As estações que essas receitas usam (fornalha...) também
 * precisam de caminho. Troncos descascados saem do tronco com o machado, sem estação.
 */
public final class MaterialBooks {
    public static final Key HAND = Key.lwe("hand");
    private static final int MAX_DEPTH = 6;

    public record Result(Map<Key, CookRecipe> recipes, Set<Key> unobtainable) {}

    private MaterialBooks() {}

    public static Result resolve(Set<Key> needed, Set<Key> base, RecipeManager manager, HolderLookup.Provider registries) {
        Map<Key, List<CookRecipe>> byOutput = new HashMap<>();
        for (RecipeHolder<?> h : manager.getRecipes()) {
            CookRecipe r = RecipeReader.convert(h, registries);
            if (r == null || r.station().path().equals("campfire") || r.station().namespace().equals("farmersdelight")) continue;
            byOutput.computeIfAbsent(r.output(), k -> new ArrayList<>()).add(r);
        }
        addStripping(byOutput);
        Resolver res = new Resolver(byOutput, base);
        Set<Key> unobtainable = new HashSet<>();
        for (Key k : needed) if (!res.obtainable(k, 0)) unobtainable.add(k);
        // Estações das receitas escolhidas também precisam existir (a bancada a aldeia já tem).
        int before = -1;
        while (before != res.chosen.size()) {
            before = res.chosen.size();
            for (CookRecipe r : List.copyOf(res.chosen.values())) {
                Key st = r.station();
                if (!st.equals(HAND) && !st.path().equals("crafting_table")) res.obtainable(st, 0);
            }
        }
        return new Result(new LinkedHashMap<>(res.chosen), unobtainable);
    }

    private static void addStripping(Map<Key, List<CookRecipe>> byOutput) {
        for (var id : BuiltInRegistries.ITEM.keySet()) {
            String p = id.getPath();
            if (!p.startsWith("stripped_")) continue;
            var src = id.withPath(p.substring("stripped_".length()));
            if (!BuiltInRegistries.ITEM.containsKey(src)) continue;
            Key out = ItemCatalogs.key(id), in = ItemCatalogs.key(src);
            byOutput.computeIfAbsent(out, k -> new ArrayList<>())
                    .add(0, new CookRecipe(Key.lwe("strip/" + p), List.of(new CookRecipe.Ingredient(List.of(in), 1)), out, 1, HAND));
        }
    }

    private static final class Resolver {
        final Map<Key, List<CookRecipe>> byOutput;
        final Set<Key> base;
        final Map<Key, CookRecipe> chosen = new LinkedHashMap<>();
        final Set<Key> failed = new HashSet<>();
        final Set<Key> visiting = new HashSet<>();

        Resolver(Map<Key, List<CookRecipe>> byOutput, Set<Key> base) {
            this.byOutput = byOutput;
            this.base = base;
        }

        boolean obtainable(Key k, int depth) {
            if (base.contains(k) || chosen.containsKey(k)) return true;
            if (failed.contains(k) || depth > MAX_DEPTH || !visiting.add(k)) return false;
            try {
                List<CookRecipe> options = new ArrayList<>(byOutput.getOrDefault(k, List.of()));
                options.sort(Comparator.comparingInt((CookRecipe r) -> stationCost(r.station()))
                        .thenComparingInt(r -> r.inputs().stream().mapToInt(CookRecipe.Ingredient::count).sum()));
                for (CookRecipe r : options) {
                    List<Key> inputs = new ArrayList<>();
                    boolean ok = true;
                    for (CookRecipe.Ingredient in : r.inputs()) {
                        Key pick = null;
                        for (Key o : in.options()) if (base.contains(o)) { pick = o; break; }
                        if (pick == null) for (Key o : in.options()) if (obtainable(o, depth + 1)) { pick = o; break; }
                        if (pick == null) { ok = false; break; }
                        inputs.add(pick);
                    }
                    if (!ok) continue;
                    // A opção escolhida vai primeiro na lista do ingrediente: é a que a aldeia procura.
                    List<CookRecipe.Ingredient> ins = new ArrayList<>();
                    for (int i = 0; i < r.inputs().size(); i++) {
                        List<Key> opts = new ArrayList<>(r.inputs().get(i).options());
                        opts.remove(inputs.get(i));
                        opts.add(0, inputs.get(i));
                        ins.add(new CookRecipe.Ingredient(opts, r.inputs().get(i).count()));
                    }
                    chosen.put(k, new CookRecipe(r.id(), ins, r.output(), r.count(), r.station()));
                    return true;
                }
                failed.add(k);
                return false;
            } finally {
                visiting.remove(k);
            }
        }

        static int stationCost(Key st) {
            return switch (st.path()) {
                case "hand" -> 0;
                case "crafting_table" -> 1;
                case "stonecutter" -> 2;
                case "furnace" -> 3;
                default -> 5;
            };
        }
    }
}
