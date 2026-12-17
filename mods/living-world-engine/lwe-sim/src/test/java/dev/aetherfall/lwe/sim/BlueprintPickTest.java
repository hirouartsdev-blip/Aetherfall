package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.build.Blueprints;
import dev.aetherfall.lwe.sim.economy.CookRecipe;
import dev.aetherfall.lwe.sim.id.Key;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Receita que aceita tábua de qualquer madeira (o baú): a vila escolhe a madeira mais farta da região, não a primeira
 * da lista (teste no pack, 2026-12-17: Vau das Pedras esperou dias por tábua de carvalho, 2 troncos por dia, com
 * lariço sobrando, 74 por dia).
 */
class BlueprintPickTest {
    static Key mc(String p) { return Key.of("minecraft", p); }
    static final Key OAK = mc("oak_log"), LARCH = Key.of("ru", "larch_log"), OAK_P = mc("oak_planks"), LARCH_P = Key.of("ru", "larch_planks"),
            CHEST = mc("chest"), TABLE = mc("crafting_table");

    static Blueprints book() {
        return new Blueprints(List.of(), List.of(
                new CookRecipe(Key.lwe("oak_p"), List.of(new CookRecipe.Ingredient(List.of(OAK), 1)), OAK_P, 4, TABLE),
                new CookRecipe(Key.lwe("larch_p"), List.of(new CookRecipe.Ingredient(List.of(LARCH), 1)), LARCH_P, 4, TABLE),
                new CookRecipe(Key.lwe("chest"), List.of(new CookRecipe.Ingredient(List.of(OAK_P, LARCH_P), 8)), CHEST, 1, TABLE)));
    }

    static Blueprints.Abundance region(Map<Key, Double> perDay) {
        return new Blueprints.Abundance() {
            @Override public boolean test(Key k) { return perDay.getOrDefault(k, 0.0) > 0; }
            @Override public double amount(Key k) { return perDay.getOrDefault(k, 0.0); }
        };
    }

    @Test
    void theChestUsesTheMostPlentifulWood() {
        Blueprints bp = book();
        Set<Key> raw = Set.of(OAK, LARCH);
        var in = new CookRecipe.Ingredient(List.of(OAK_P, LARCH_P), 8);
        assertEquals(LARCH_P, bp.pick(in, k -> 0, raw::contains, region(Map.of(OAK, 2.0, LARCH, 74.0))), "lariço é o que sobra");
        assertEquals(OAK_P, bp.pick(in, k -> 0, raw::contains, region(Map.of(OAK, 60.0, LARCH, 3.0))), "num carvalhal, carvalho");
        assertEquals(OAK_P, bp.pick(in, k -> k.equals(OAK_P) ? 8 : 0, raw::contains, region(Map.of(OAK, 2.0, LARCH, 74.0))),
                "tábua já guardada vem primeiro");
    }
}
