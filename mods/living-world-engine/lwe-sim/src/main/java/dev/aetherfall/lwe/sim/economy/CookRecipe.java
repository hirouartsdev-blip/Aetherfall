package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Receita de comida que um cozinheiro sabe fazer. O mod monta a lista a partir das receitas reais
 * do jogo (fogueira, defumador, fornalha, mesa de trabalho e, se instalado, a panela do Farmer's
 * Delight), então nada aqui é inventado: muda com os mods e datapacks do servidor.
 *
 * @param inputs  ingredientes; cada um aceita qualquer item da lista (vindo de tags)
 * @param station onde se faz (ex.: minecraft:campfire, farmersdelight:cooking_pot)
 */
public record CookRecipe(Key id, List<Ingredient> inputs, Key output, int count, Key station) {
    public record Ingredient(List<Key> options, int count) {}
}
