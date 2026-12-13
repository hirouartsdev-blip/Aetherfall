package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.Map;

/** Monta o {@link ItemCatalog} da simulação a partir do registro de itens do jogo (inclui itens de outros mods). */
public final class ItemCatalogs {
    private ItemCatalogs() {}

    /**
     * Comida = todo item com FoodProperties que não causa efeito nocivo (carne podre, baiacu e
     * olho de aranha ficam de fora). A nutrição é a mesma que o jogador recebe.
     */
    public static ItemCatalog fromRegistry() {
        Map<Key, Integer> nutrition = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            FoodProperties food = item.components().get(DataComponents.FOOD);
            if (food == null || food.nutrition() <= 0) continue;
            boolean harmful = food.effects().stream()
                    .anyMatch(e -> e.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
            if (harmful) continue;
            nutrition.put(key(BuiltInRegistries.ITEM.getKey(item)), food.nutrition());
        }
        return ItemCatalog.of(nutrition);
    }

    /** O item existe no jogo (mod instalado). */
    public static boolean exists(Key key) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id(key));
    }

    public static Key key(ResourceLocation id) {
        return new Key(id.getNamespace(), id.getPath());
    }

    public static ResourceLocation id(Key key) {
        return ResourceLocation.fromNamespaceAndPath(key.namespace(), key.path());
    }
}
