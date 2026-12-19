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
    /** Tronco da região → (item de carvalho da planta → item dessa madeira). Só pares que a aldeia sabe fazer. */
    private final Map<Key, Map<Key, Key>> woods;
    private final List<CookRecipe> recipes;
    private final Map<Key, CookRecipe> byOutput = new LinkedHashMap<>();

    public Blueprints(List<BuildingPlan> plans, List<CookRecipe> recipes) {
        this(plans, recipes, Map.of());
    }

    /**
     * @param woods  para cada tronco que dá para usar no lugar do carvalho, o que vira o quê
     *               (minecraft:oak_planks → minecraft:spruce_planks...). Vem do lado do jogo, que confere o
     *               registro de itens e as receitas.
     */
    public Blueprints(List<BuildingPlan> plans, List<CookRecipe> recipes, Map<Key, Map<Key, Key>> woods) {
        Map<Key, Map<Key, Key>> w = new LinkedHashMap<>();
        woods.forEach((k, v) -> w.put(k, Map.copyOf(v)));
        this.woods = Collections.unmodifiableMap(w);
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
        return expand(need, have, raw, raw);
    }

    /**
     * Como {@link #expand(Map, java.util.function.ToIntFunction, java.util.function.Predicate)}, preferindo, entre as
     * opções de um ingrediente (tábua de abeto sai de qualquer tronco de abeto), a que existe na região.
     */
    public Map<Key, Integer> expand(Map<Key, Integer> need, java.util.function.ToIntFunction<Key> have,
                                    java.util.function.Predicate<Key> raw, java.util.function.Predicate<Key> available) {
        Map<Key, Integer> out = new LinkedHashMap<>();
        Map<Key, Integer> used = new java.util.HashMap<>();
        for (var e : need.entrySet()) expand(e.getKey(), e.getValue(), have, raw, available, used, out, 0);
        return out;
    }

    /** Qual opção de um ingrediente usar: a que há no estoque, senão a que se coleta, senão a que tem receita. */
    public Key pick(CookRecipe.Ingredient in, java.util.function.ToIntFunction<Key> have, java.util.function.Predicate<Key> raw) {
        return pick(in, have, raw, raw);
    }

    /** Como o outro, mas entre as que se coletam prefere a que existe na região ({@code available}). */
    public Key pick(CookRecipe.Ingredient in, java.util.function.ToIntFunction<Key> have, java.util.function.Predicate<Key> raw,
                    java.util.function.Predicate<Key> available) {
        for (Key o : in.options()) if (have.applyAsInt(o) >= in.count()) return o;
        if (available instanceof Abundance ab) {
            // Entre as que a região dá, a mais farta (lariço com 74 por dia antes de carvalho com 2: o baú da casa
            // esperava tábua de carvalho que a plantação gastava; teste no pack, 2026-12-17).
            Key best = null;
            double most = 0;
            for (Key o : in.options()) {
                double a = raw.test(o) ? (available.test(o) ? ab.amount(o) : 0) : reachable(o, raw, available, 3) ? richness(o, raw, ab, 3) : 0;
                if (a > most) { most = a; best = o; }
            }
            if (best != null) return best;
        }
        for (Key o : in.options()) if (raw.test(o) && available.test(o)) return o;
        // Feito de outra coisa (tábua de qualquer madeira para a bancada): a opção que dá para fazer com o que
        // existe na região. Sem isso a bancada pedia tábua de carvalho numa selva sem carvalho (teste no pack).
        for (Key o : in.options()) if (!raw.test(o) && reachable(o, raw, available, 3)) return o;
        for (Key o : in.options()) if (raw.test(o)) return o;
        for (Key o : in.options()) if (byOutput.containsKey(o)) return o;
        return in.options().get(0);
    }

    /** O que a região dá: além de sim/não, quanto (por dia) de cada matéria-prima. */
    public interface Abundance extends java.util.function.Predicate<Key> {
        double amount(Key k);
    }

    /** Quanto a região dá do mais escasso dos ingredientes de {@code item} (cada um na sua melhor opção). */
    private double richness(Key item, java.util.function.Predicate<Key> raw, Abundance ab, int depth) {
        if (raw.test(item)) return ab.test(item) ? ab.amount(item) : 0;
        CookRecipe r = byOutput.get(item);
        if (r == null || depth <= 0) return 0;
        double min = Double.MAX_VALUE;
        for (CookRecipe.Ingredient in : r.inputs()) {
            double best = 0;
            for (Key o : in.options()) best = Math.max(best, richness(o, raw, ab, depth - 1));
            min = Math.min(min, best);
        }
        return min == Double.MAX_VALUE ? 0 : min;
    }

    /** Dá para chegar a {@code item} só com o que se coleta na região (até {@code depth} receitas)? */
    private boolean reachable(Key item, java.util.function.Predicate<Key> raw, java.util.function.Predicate<Key> available, int depth) {
        if (raw.test(item)) return available.test(item);
        CookRecipe r = byOutput.get(item);
        if (r == null || depth <= 0) return false;
        for (CookRecipe.Ingredient in : r.inputs()) {
            boolean any = false;
            for (Key o : in.options()) if (reachable(o, raw, available, depth - 1)) { any = true; break; }
            if (!any) return false;
        }
        return true;
    }

    private void expand(Key item, int amount, java.util.function.ToIntFunction<Key> have, java.util.function.Predicate<Key> raw,
                        java.util.function.Predicate<Key> available, Map<Key, Integer> used, Map<Key, Integer> out, int depth) {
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
            expand(pick(in, have, raw, available), batches * in.count(), have, raw, available, used, out, depth + 1);
        }
    }

    /** Troncos que podem trocar o carvalho das plantas. */
    public java.util.Set<Key> woods() { return woods.keySet(); }

    /** O que vira o quê com esta madeira (vazio: fica tudo de carvalho). */
    public Map<Key, Key> palette(Key wood) { return woods.getOrDefault(wood, Map.of()); }

    /**
     * A mesma construção feita com outra madeira: os materiais de carvalho viram os desta madeira. Sem
     * paleta para ela, devolve a planta como está.
     */
    public BuildingPlan withWood(BuildingPlan p, java.util.Optional<Key> wood) {
        if (p.def().asIs()) return p;                      // estrutura usada como o mod dela fez
        if (p.def().wood().isPresent()) wood = p.def().wood(); // madeira fixa da construção (ex.: Pillagers)
        if (wood.isEmpty()) return p;
        Map<Key, Key> pal = palette(wood.get());
        if (pal.isEmpty()) return p;
        Map<Key, Integer> mats = new LinkedHashMap<>();
        p.materials().forEach((k, n) -> mats.merge(pal.getOrDefault(k, k), n, Integer::sum));
        return new BuildingPlan(p.def(), p.sizeX(), p.sizeY(), p.sizeZ(), p.steps(), mats, p.stations(), p.beds(), p.storage(), p.missing(), p.livable());
    }

    /** A madeira que a obra desta planta vai usar: a fixa da construção, senão a da região (vazio = carvalho). */
    public static java.util.Optional<Key> woodFor(BuildingPlan p, java.util.Optional<Key> regional) {
        if (p.def().asIs()) return java.util.Optional.empty();
        return p.def().wood().isPresent() ? p.def().wood() : regional;
    }

    /** Existe alguma planta desta função que a espécie sabe construir (moradia precisa ter cama). */
    public boolean canBuild(BuildingFunction f, Key species) {
        return canBuild(f, species, dev.aetherfall.lwe.sim.settlement.SettlementTier.CAPITAL);
    }

    /** Como {@link #canBuild(BuildingFunction, Key)}, só com as plantas que este nível de vila já permite. */
    public boolean canBuild(BuildingFunction f, Key species, dev.aetherfall.lwe.sim.settlement.SettlementTier tier) {
        for (BuildingPlan p : plans.values()) {
            if (p.def().function() != f || !p.buildable() || !p.def().builtBy(species) || !p.def().allowedAt(tier)) continue;
            if (f == BuildingFunction.HOUSING && p.beds() == 0) continue;
            return true;
        }
        return false;
    }

    public Collection<BuildingPlan> plans() { return Collections.unmodifiableCollection(plans.values()); }
    public Optional<BuildingPlan> plan(Key id) { return Optional.ofNullable(plans.get(id)); }
    /** Receitas de material (uma por item produzido). */
    public List<CookRecipe> recipes() { return recipes; }
}
