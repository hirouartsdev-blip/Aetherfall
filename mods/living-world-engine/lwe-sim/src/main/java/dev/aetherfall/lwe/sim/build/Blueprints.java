package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Catálogo de construções analisadas e das receitas que transformam o que se coleta nos
 * materiais delas (tronco → tábua → escada, areia → vidro...).
 */
public final class Blueprints {
    public static final Blueprints EMPTY = new Blueprints(List.of(), List.of());

    private final Map<Key, BuildingPlan> plans = new LinkedHashMap<>();
    private final List<CookRecipe> recipes;
    private final Map<Key, CookRecipe> byOutput = new LinkedHashMap<>();

    public Blueprints(List<BuildingPlan> plans, List<CookRecipe> recipes) {
        for (BuildingPlan p : plans) this.plans.put(p.id(), p);
        this.recipes = List.copyOf(recipes);
        for (CookRecipe r : recipes) byOutput.putIfAbsent(r.output(), r);
    }

    /** A receita escolhida para produzir {@code item}, se houver. */
    public Optional<CookRecipe> recipeFor(Key item) {
        return Optional.ofNullable(byOutput.get(item));
    }

    /**
     * Abre uma lista de materiais até o que se coleta: 40 tábuas viram 10 troncos; 3 portas viram 6
     * tábuas, que viram troncos... O que já está guardado é descontado em cada nível. O resultado tem
     * todos os níveis (material final, intermediários e brutos), cada um com o que falta dele.
     *
     * @param have  quanto de cada item já há no estoque
     * @param raw   itens que se obtêm sem receita (coleta, lavoura, criação)
     */
    public Map<Key, Integer> expand(Map<Key, Integer> need, java.util.function.ToIntFunction<Key> have,
                                    java.util.function.Predicate<Key> raw) {
        Map<Key, Integer> out = new LinkedHashMap<>();
        Map<Key, Integer> used = new java.util.HashMap<>();
        for (var e : need.entrySet()) expand(e.getKey(), e.getValue(), have, raw, used, out, 0);
        return out;
    }

    /** Qual opção de um ingrediente usar: a que há no estoque, senão a que se coleta, senão a que tem receita. */
    public Key pick(CookRecipe.Ingredient in, java.util.function.ToIntFunction<Key> have, java.util.function.Predicate<Key> raw) {
        for (Key o : in.options()) if (have.applyAsInt(o) >= in.count()) return o;
        for (Key o : in.options()) if (raw.test(o)) return o;
        for (Key o : in.options()) if (byOutput.containsKey(o)) return o;
        return in.options().get(0);
    }

    private void expand(Key item, int amount, java.util.function.ToIntFunction<Key> have, java.util.function.Predicate<Key> raw,
                        Map<Key, Integer> used, Map<Key, Integer> out, int depth) {
        if (amount <= 0) return;
        int free = Math.max(0, have.applyAsInt(item) - used.getOrDefault(item, 0));
        int fromStock = Math.min(free, amount);
        used.merge(item, fromStock, Integer::sum);
        int missing = amount - fromStock;
        if (missing <= 0) return;
        out.merge(item, missing, Integer::sum);
        CookRecipe r = raw.test(item) ? null : byOutput.get(item);
        if (r == null || depth >= 8) return;
        int batches = (missing + r.count() - 1) / r.count();
        for (CookRecipe.Ingredient in : r.inputs()) {
            expand(pick(in, have, raw), batches * in.count(), have, raw, used, out, depth + 1);
        }
    }

    public Collection<BuildingPlan> plans() { return Collections.unmodifiableCollection(plans.values()); }
    public Optional<BuildingPlan> plan(Key id) { return Optional.ofNullable(plans.get(id)); }
    /** Receitas de material (uma por item produzido). */
    public List<CookRecipe> recipes() { return recipes; }
}
