package dev.aetherfall.lwe.sim.life;

import dev.aetherfall.lwe.sim.id.Key;

import java.util.Map;

/**
 * O que a simulação precisa saber sobre itens sem depender do Minecraft.
 * O mod preenche a partir do registro de itens (por exemplo, a nutrição vem das FoodProperties).
 */
public interface ItemCatalog {
    ItemCatalog EMPTY = item -> 0;

    /** Pontos de comida do item (como no Minecraft: pão = 5). Zero se não for comida. */
    int nutrition(Key item);

    default boolean isFood(Key item) {
        return nutrition(item) > 0;
    }

    static ItemCatalog of(Map<Key, Integer> nutrition) {
        Map<Key, Integer> copy = Map.copyOf(nutrition);
        return item -> copy.getOrDefault(item, 0);
    }
}
