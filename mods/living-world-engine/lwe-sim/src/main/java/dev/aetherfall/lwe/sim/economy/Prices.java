package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ItemCatalog;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Quanto vale cada item, em "pontos" (a mesma moeda de troca dos comerciantes: 1 ponto ≈ 1 osso).
 *
 * <p>O valor base vem, nesta ordem: do que os comerciantes das facções pagam ou cobram (datapack), de uma
 * tabela pequena de materiais comuns, da comida (nutrição) e, por fim, um valor padrão baixo.
 *
 * <p>O preço numa vila muda com a falta: item que a vila precisa e não tem fica caro (até 3×); item que sobra
 * fica barato (até metade). É o mesmo preço que o comerciante da vila usa com o jogador e que as caravanas usam
 * para escolher o que levar.
 */
public final class Prices {
    /** Valor de itens comuns que não estão nos comerciantes (pontos por item). */
    private static final Map<String, Float> COMMON = Map.ofEntries(
            Map.entry("minecraft:cobblestone", 0.1f), Map.entry("minecraft:stone", 0.15f), Map.entry("minecraft:dirt", 0.02f),
            Map.entry("minecraft:oak_planks", 0.15f), Map.entry("minecraft:spruce_planks", 0.15f),
            Map.entry("minecraft:birch_planks", 0.15f), Map.entry("minecraft:stick", 0.05f),
            Map.entry("minecraft:coal", 1f), Map.entry("minecraft:charcoal", 0.8f),
            Map.entry("minecraft:raw_iron", 4f), Map.entry("minecraft:iron_ingot", 5f), Map.entry("minecraft:iron_nugget", 0.5f),
            Map.entry("minecraft:raw_copper", 2f), Map.entry("minecraft:copper_ingot", 2.5f),
            Map.entry("minecraft:raw_gold", 6f), Map.entry("minecraft:gold_ingot", 7f),
            Map.entry("minecraft:diamond", 24f), Map.entry("minecraft:emerald", 12f), Map.entry("minecraft:lapis_lazuli", 1.5f),
            Map.entry("minecraft:redstone", 1f), Map.entry("minecraft:leather", 3f), Map.entry("minecraft:white_wool", 1f),
            Map.entry("minecraft:arrow", 0.4f), Map.entry("minecraft:flint", 0.3f), Map.entry("minecraft:feather", 0.3f),
            Map.entry("minecraft:string", 0.4f), Map.entry("minecraft:gunpowder", 1.5f), Map.entry("minecraft:bone", 1f),
            Map.entry("minecraft:wheat", 0.5f), Map.entry("minecraft:wheat_seeds", 0.05f),
            Map.entry("livingworld:cannonball", 3f), Map.entry("minecraft:glass", 0.4f), Map.entry("minecraft:torch", 0.2f));

    /** Preço mínimo e máximo em relação ao valor base. */
    public static final float CHEAPEST = 0.5f, DEAREST = 3f;

    private final Map<Key, Float> base = new HashMap<>();
    private final ItemCatalog catalog;

    public Prices(List<TradeDef> traders, ItemCatalog catalog) {
        this.catalog = catalog;
        Map<Key, float[]> sum = new HashMap<>();
        for (TradeDef d : traders) {
            for (TradeDef.Offer o : d.sells()) add(sum, o);
            for (TradeDef.Offer o : d.buys()) add(sum, o);
        }
        sum.forEach((k, v) -> base.put(k, v[0] / v[1]));
    }

    private static void add(Map<Key, float[]> sum, TradeDef.Offer o) {
        if (o.price() <= 0) return;
        float[] v = sum.computeIfAbsent(o.item(), k -> new float[2]);
        v[0] += o.price();
        v[1]++;
    }

    /** Valor base de um item, sem falta nem sobra. */
    public float base(Key item) {
        Float b = base.get(item);
        if (b != null) return b;
        Float c = COMMON.get(item.toString());
        if (c != null) return c;
        int food = catalog.nutrition(item);
        if (food > 0) return 0.4f * food;
        String path = item.path();
        if (path.endsWith("_log") || path.endsWith("_stem")) return 0.5f;
        if (path.endsWith("_planks")) return 0.15f;
        return 0.5f;
    }

    /**
     * Preço na vila: {@code base × (quer + 16) / (tem + 16)}, limitado entre {@link #CHEAPEST} e {@link #DEAREST}
     * vezes o base. {@code want} é quanto a vila quer ter (obras, reserva, a quantia que ela nunca vende).
     */
    public float price(Key item, int have, int want) {
        float f = (Math.max(0, want) + 16f) / (Math.max(0, have) + 16f);
        return base(item) * Math.max(CHEAPEST, Math.min(DEAREST, f));
    }

    /** Valor de um punhado de itens pelo valor base. */
    public float value(Map<Key, Integer> items) {
        float v = 0;
        for (var e : items.entrySet()) v += base(e.getKey()) * e.getValue();
        return v;
    }
}
