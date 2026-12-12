package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Catálogo de construções da simulação e as receitas de material (tábua ← tronco, vidro ← areia...)
 * que levam do que a aldeia coleta até cada material.
 */
public final class Blueprints {
    public static final Blueprints EMPTY = new Blueprints(List.of(), List.of());
    private static final int MAX_DEPTH = 8;

    private final List<BuildingPlan> plans;
    private final List<CookRecipe> recipes;
    private final Map<Key, BuildingPlan> byId = new HashMap<>();
    private final Map<Key, CookRecipe> byOutput = new HashMap<>();

    public Blueprints(List<BuildingPlan> plans, List<CookRecipe> recipes) {
        this.plans = List.copyOf(plans);
        this.recipes = List.copyOf(recipes);
        for (BuildingPlan p : this.plans) byId.put(p.id(), p);
        for (CookRecipe r : this.recipes) byOutput.putIfAbsent(r.output(), r);
    }

    public List<BuildingPlan> plans() { return plans; }
    public List<CookRecipe> recipes() { return recipes; }

    public Optional<BuildingPlan> plan(Key id) {
        return Optional.ofNullable(byId.get(id));
    }

    public Optional<CookRecipe> recipeFor(Key output) {
        return Optional.ofNullable(byOutput.get(output));
    }

    /**
     * Qual item usar num ingrediente que aceita vários: o que há mais no estoque; sem nenhum, o que se
     * coleta; depois o que tem receita.
     */
    public Key pick(CookRecipe.Ingredient in, ToIntFunction<Key> have, Predicate<Key> raw) {
        Key best = null;
        int bestHave = 0;
        for (Key k : in.options()) {
            int h = have.applyAsInt(k);
            if (h > bestHave) { bestHave = h; best = k; }
        }
        if (best != null) return best;
        for (Key k : in.options()) if (raw.test(k)) return k;
        for (Key k : in.options()) if (byOutput.containsKey(k)) return k;
        return in.options().get(0);
    }

    /**
     * Tudo o que falta para ter {@code need}, descendo pelas receitas: materiais fabricados entram pela
     * quantidade que falta fabricar; materiais brutos, pela quantidade total pedida (a coleta mantém o
     * estoque normal mais isso). A ordem é do topo para baixo (porta antes da tábua).
     */
    public Map<Key, Integer> expand(Map<Key, Integer> need, ToIntFunction<Key> have, Predicate<Key> raw) {
        Map<Key, Integer> out = new LinkedHashMap<>();
        Map<Key, Integer> requested = new HashMap<>();
        for (var e : need.entrySet()) add(e.getKey(), e.getValue(), have, raw, out, requested, 0);
        out.values().removeIf(v -> v <= 0);
        return out;
    }

    private void add(Key k, int n, ToIntFunction<Key> have, Predicate<Key> raw, Map<Key, Integer> out,
                     Map<Key, Integer> requested, int depth) {
        if (n <= 0) return;
        if (raw.test(k)) {
            out.merge(k, n, Integer::sum);
            return;
        }
        int before = requested.getOrDefault(k, 0);
        int after = before + n;
        requested.put(k, after);
        int h = have.applyAsInt(k);
        int shortBefore = Math.max(0, before - h), shortAfter = Math.max(0, after - h);
        int delta = shortAfter - shortBefore;
        if (delta <= 0) return;
        out.merge(k, delta, Integer::sum);
        CookRecipe r = byOutput.get(k);
        if (r == null || depth >= MAX_DEPTH) return;
        int c = Math.max(1, r.count());
        int batches = ceil(shortAfter, c) - ceil(shortBefore, c);
        for (CookRecipe.Ingredient in : r.inputs())
            add(pick(in, have, raw), batches * in.count(), have, raw, out, requested, depth + 1);
    }

    private static int ceil(int a, int b) {
        return (a + b - 1) / b;
    }
}
